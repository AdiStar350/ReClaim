package com.example.reclaim.ui.report;

import android.Manifest;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.location.Address;
import android.location.Geocoder;
import android.net.Uri;
import android.os.Bundle;
import android.text.TextUtils;
import android.util.Log;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.content.FileProvider;
import androidx.core.os.BundleCompat;

import com.bumptech.glide.Glide;
import com.example.reclaim.R;
import com.example.reclaim.data.AppStateEvents;
import com.example.reclaim.data.PendingReportStore;
import com.example.reclaim.databinding.ActivityReportBinding;
import com.example.reclaim.model.Item;
import com.example.reclaim.network.ReClaimApiService;
import com.example.reclaim.network.RetrofitClient;
import com.example.reclaim.network.TokenManager;
import com.example.reclaim.storage.ImageUploadService;
import com.example.reclaim.sync.NetworkMonitor;
import com.example.reclaim.util.ConnectionToasts;
import com.example.reclaim.util.SystemBars;
import com.google.android.gms.location.FusedLocationProviderClient;
import com.google.android.gms.location.LocationServices;
import com.google.android.gms.location.Priority;
import com.google.android.gms.maps.CameraUpdateFactory;
import com.google.android.gms.maps.GoogleMap;
import com.google.android.gms.maps.OnMapReadyCallback;
import com.google.android.gms.maps.SupportMapFragment;
import com.google.android.gms.maps.model.LatLng;
import com.google.android.gms.maps.model.Marker;
import com.google.android.gms.maps.model.MarkerOptions;
import com.google.android.gms.tasks.CancellationTokenSource;
import com.google.android.libraries.places.api.Places;
import com.google.android.libraries.places.api.model.AutocompletePrediction;
import com.google.android.libraries.places.api.model.Place;
import com.google.android.libraries.places.api.net.FetchPlaceRequest;
import com.google.android.libraries.places.api.net.PlacesClient;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.io.File;
import java.io.IOException;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

/**
 * Form for a new lost or found report: details, photo, and a map for the place.
 */
public class ReportActivity extends AppCompatActivity implements OnMapReadyCallback {

    private static final String TAG = "ReportActivity";

    public static final String EXTRA_ITEM_ID = "extra_item_id";
    public static final String EXTRA_LOCK_FOUND_TYPE = "extra_lock_found_type";
    public static final String EXTRA_TARGET_LOST_REPORT_ID = "extra_target_lost_report_id";

    private static final String STATE_SELECTED_IMAGE = "state_selected_image";
    private static final String STATE_CAMERA_IMAGE = "state_camera_image";
    private static final String STATE_EXISTING_IMAGE = "state_existing_image";
    private static final String STATE_PIN = "state_pin";
    private static final String STATE_PIN_ADDRESS = "state_pin_address";
    private static final String STATE_LOCK_FOUND = "state_lock_found";
    private static final String STATE_FORM_FILLED = "state_form_filled";

    /** How far the map is zoomed. */
    private static final float DEFAULT_ZOOM = 15f;

    /** Starting map position (Tel Aviv). */
    private static final LatLng DEFAULT_LOCATION = new LatLng(32.0853, 34.7818);

    private ActivityReportBinding binding;
    private ReClaimApiService apiService;
    private final ExecutorService uploadExecutor = Executors.newSingleThreadExecutor();

    // Photo
    /** Photo just taken with the camera. */
    private Uri cameraImageUri;

    /** Photo chosen for this report. */
    private Uri selectedImageUri;

    // Map and place
    private GoogleMap googleMap;
    private Marker currentMarker;
    private FusedLocationProviderClient fusedLocationClient;
    private LatLng selectedLatLng;
    /** The address text that {@link #selectedLatLng} stands for. */
    @androidx.annotation.Nullable
    private String pinAddress;
    @androidx.annotation.Nullable
    private PlacesAutocompleteAdapter placesAdapter;
    @androidx.annotation.Nullable
    private PlacesClient placesClient;
    @androidx.annotation.Nullable
    private String editingItemId;
    @androidx.annotation.Nullable
    private String existingImageUrl;
    @androidx.annotation.Nullable
    private String targetLostReportId;
    private boolean lockFoundType;
    /** True once the fields hold the report being edited. They then belong to the user. */
    private boolean formFilled;

    // ---
    //  Photo, gallery, and permission results
    // ---

    /**
     * Opens the camera. {@code true} if a photo was saved to {@link #cameraImageUri}.
     */
    private final ActivityResultLauncher<Uri> cameraLauncher =
            registerForActivityResult(new ActivityResultContracts.TakePicture(), success -> {
                if (success && cameraImageUri != null) {
                    selectedImageUri = cameraImageUri;
                    displaySelectedImage(selectedImageUri);
                }
            });

    /**
     * Opens the gallery. Returns the photo the user picked.
     */
    private final ActivityResultLauncher<String> galleryLauncher =
            registerForActivityResult(new ActivityResultContracts.GetContent(), uri -> {
                if (uri != null) {
                    selectedImageUri = uri;
                    displaySelectedImage(uri);
                }
            });

    /**
     * Asks for camera permission. If allowed, opens the camera.
     */
    private final ActivityResultLauncher<String> cameraPermissionLauncher =
            registerForActivityResult(new ActivityResultContracts.RequestPermission(), granted -> {
                if (granted) {
                    launchCamera();
                } else {
                    Toast.makeText(this,
                            R.string.msg_camera_permission_required,
                            Toast.LENGTH_SHORT).show();
                }
            });

    /**
     * Asks for location permission. If allowed, uses the current place.
     */
    private final ActivityResultLauncher<String[]> locationPermissionLauncher =
            registerForActivityResult(
                    new ActivityResultContracts.RequestMultiplePermissions(), result -> {
                        boolean fineGranted = Boolean.TRUE.equals(
                                result.get(Manifest.permission.ACCESS_FINE_LOCATION));

                        boolean coarseGranted = Boolean.TRUE.equals(
                                result.get(Manifest.permission.ACCESS_COARSE_LOCATION));

                        if (fineGranted || coarseGranted) {
                            fetchCurrentLocation();
                        } else {
                            Toast.makeText(this,
                                    R.string.msg_location_permission_required,
                                    Toast.LENGTH_SHORT).show();
                        }
                    });

    // ---
    //  Opening the screen
    // ---

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        binding = ActivityReportBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());
        SystemBars.padBottom(binding.getRoot());

        fusedLocationClient = LocationServices.getFusedLocationProviderClient(this);
        apiService = RetrofitClient.getApiService();

        setupToolbar();
        setupCategoryDropdown();
        setupImageCapture();
        setupLocationPicker();
        setupReportTypeChips();
        setupSubmitButton();

        editingItemId = getIntent().getStringExtra(EXTRA_ITEM_ID);
        targetLostReportId = getIntent().getStringExtra(EXTRA_TARGET_LOST_REPORT_ID);
        lockFoundType = getIntent().getBooleanExtra(EXTRA_LOCK_FOUND_TYPE, false)
                || !TextUtils.isEmpty(targetLostReportId);
        if (savedInstanceState != null) {
            restoreState(savedInstanceState);
        }
        applyFoundTypeLock();

        if (editingItemId != null) {
            if (getSupportActionBar() != null) {
                getSupportActionBar().setTitle(R.string.report_edit_title);
            }

            if (!formFilled) {
                loadExistingItem(editingItemId);
            }
        }
    }

    /** Keeps the photo, the pin, and edits when the phone is turned. Android keeps the text. */
    private void restoreState(@NonNull Bundle state) {
        formFilled = state.getBoolean(STATE_FORM_FILLED);
        lockFoundType |= state.getBoolean(STATE_LOCK_FOUND);
        pinAddress = state.getString(STATE_PIN_ADDRESS);
        selectedLatLng = BundleCompat.getParcelable(state, STATE_PIN, LatLng.class);
        existingImageUrl = state.getString(STATE_EXISTING_IMAGE);
        cameraImageUri = BundleCompat.getParcelable(state, STATE_CAMERA_IMAGE, Uri.class);
        selectedImageUri = BundleCompat.getParcelable(state, STATE_SELECTED_IMAGE, Uri.class);
        if (selectedImageUri != null) {
            displaySelectedImage(selectedImageUri);
        } else if (!TextUtils.isEmpty(existingImageUrl)) {
            displayImage(existingImageUrl);
        }
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putBoolean(STATE_FORM_FILLED, formFilled);
        outState.putBoolean(STATE_LOCK_FOUND, lockFoundType);
        outState.putString(STATE_PIN_ADDRESS, pinAddress);
        outState.putParcelable(STATE_PIN, selectedLatLng);
        outState.putString(STATE_EXISTING_IMAGE, existingImageUrl);
        outState.putParcelable(STATE_CAMERA_IMAGE, cameraImageUri);
        outState.putParcelable(STATE_SELECTED_IMAGE, selectedImageUri);
    }

    @Override
    protected void onRestoreInstanceState(@NonNull Bundle savedInstanceState) {
        super.onRestoreInstanceState(savedInstanceState);
        // Restoring the text also filters the list down to that one category. Show all again.
        if (binding.dropdownCategory.getAdapter() instanceof ArrayAdapter<?> categories) {
            categories.getFilter().filter(null);
        }
    }

    private void loadExistingItem(String itemId) {
        String authHeader = TokenManager.getAuthHeader(this);

        if (authHeader == null) {
            return;
        }

        apiService.getItemById(authHeader, itemId).enqueue(new Callback<Item>() {
            @Override
            public void onResponse(@NonNull Call<Item> call, @NonNull Response<Item> response) {
                if (!response.isSuccessful() || response.body() == null) {
                    Toast.makeText(ReportActivity.this,
                            R.string.error_generic, Toast.LENGTH_SHORT).show();
                    return;
                }
                populateForm(response.body());
            }

            @Override
            public void onFailure(@NonNull Call<Item> call, @NonNull Throwable t) {
                Toast.makeText(ReportActivity.this,
                        R.string.error_generic, Toast.LENGTH_SHORT).show();
            }
        });
    }

    private void populateForm(@NonNull Item item) {
        formFilled = true;
        binding.editItemTitle.setText(item.getTitle());
        binding.editDescription.setText(item.getDescription());
        binding.dropdownCategory.setText(item.getCategory(), false);
        binding.editLocation.setText(item.getLocation(), false);
        binding.editVerification.setText(item.getVerificationQuestion());

        if ("Lost".equalsIgnoreCase(item.getType())) {
            binding.chipTypeLost.setChecked(true);
        } else {
            binding.chipTypeFound.setChecked(true);
        }
        updateVerificationVisibility();

        if (!TextUtils.isEmpty(item.getTargetLostReportId())) {
            // A private found report cannot become a lost one.
            lockFoundType = true;
            binding.chipTypeLost.setEnabled(false);
        }

        existingImageUrl = item.getImageUrl();

        if (selectedImageUri == null && !TextUtils.isEmpty(existingImageUrl)) {
            displayImage(existingImageUrl);
        }

        if (item.getLatitude() != null && item.getLongitude() != null) {
            placeMarker(new LatLng(item.getLatitude(), item.getLongitude()), item.getLocation());

            if (googleMap != null) {
                googleMap.moveCamera(CameraUpdateFactory.newLatLngZoom(selectedLatLng, DEFAULT_ZOOM));
            }
        }
    }

    // ---
    //  Toolbar
    // ---

    /**
     * Sets the toolbar and a back button.
     */
    private void setupToolbar() {
        setSupportActionBar(binding.toolbarReport);

        if (getSupportActionBar() != null) {
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
            getSupportActionBar().setDisplayShowHomeEnabled(true);
        }
    }

    // ---
    //  Category list
    // ---

    /**
     * Fills the category list.
     */
    private void setupCategoryDropdown() {
        ArrayAdapter<String> adapter = new ArrayAdapter<>(
                this,
                R.layout.item_dropdown_category,
                getResources().getStringArray(R.array.item_categories)
        );
        binding.dropdownCategory.setAdapter(adapter);
    }

    // ---
    //  Photo (camera or gallery)
    // ---

    /**
     * Tapping the card or photo opens a choice of camera or gallery.
     */
    private void setupImageCapture() {
        // Card tap opens the chooser
        binding.cardImageCapture.setOnClickListener(v -> showImageChooserDialog());

        // Photo tap also opens the chooser, so it can be replaced.
        binding.imagePreview.setOnClickListener(v -> showImageChooserDialog());

        // Gallery button skips the chooser
        binding.btnChoosePhoto.setOnClickListener(v -> launchGallery());
    }

    /**
     * Asks whether to take a photo or pick one.
     */
    private void showImageChooserDialog() {
        String[] options = {
                getString(R.string.btn_take_photo),
                getString(R.string.btn_choose_photo)
        };

        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.dialog_choose_image_title)
                .setItems(options, (dialog, which) -> {
                    if (which == 0) {
                        requestCameraPermissionAndLaunch();
                    } else {
                        launchGallery();
                    }
                })
                .show();
    }

    /**
     * Opens the camera if allowed, or asks first.
     */
    private void requestCameraPermissionAndLaunch() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA)
                == PackageManager.PERMISSION_GRANTED) {
            launchCamera();
        } else {
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA);
        }
    }

    /**
     * Makes a temp file and opens the camera.
     */
    private void launchCamera() {
        File imageDir = new File(getCacheDir(), "images");

        if (!imageDir.exists()) {
            imageDir.mkdirs();
        }

        File imageFile = new File(imageDir, "report_" + System.currentTimeMillis() + ".jpg");

        cameraImageUri = FileProvider.getUriForFile(
                this,
                getApplicationContext().getPackageName() + ".fileprovider",
                imageFile
        );

        cameraLauncher.launch(cameraImageUri);
    }

    /**
     * Opens the gallery, images only.
     */
    private void launchGallery() { galleryLauncher.launch("image/*"); }

    /**
     * Shows the photo and hides the placeholder.
     *
     * @param uri the photo to show
     */
    private void displaySelectedImage(@NonNull Uri uri) {
        displayImage(uri);
    }

    /**
     * Shows a photo in the preview. Tapping it can replace it.
     *
     * @param model the photo to show
     */
    private void displayImage(@NonNull Object model) {
        // Hide the placeholder
        binding.layoutPhotoPlaceholder.setVisibility(View.GONE);
        binding.imagePreview.setVisibility(View.VISIBLE);

        Glide.with(this)
                .load(model)
                .centerCrop()
                .into(binding.imagePreview);
    }

    // ---
    //  Map and current place
    // ---

    /**
     * Sets up the map and the current-place button.
     */
    private void setupLocationPicker() {
        SupportMapFragment mapFragment = (SupportMapFragment)
                getSupportFragmentManager().findFragmentById(R.id.map_picker);

        if (mapFragment != null) {
            mapFragment.getMapAsync(this);
        }

        setupPlacesAutocomplete();

        binding.btnUseCurrentLocation.setOnClickListener(v -> {
            if (hasLocationPermission()) {
                fetchCurrentLocation();
            } else {
                locationPermissionLauncher.launch(new String[]{
                        Manifest.permission.ACCESS_FINE_LOCATION,
                        Manifest.permission.ACCESS_COARSE_LOCATION
                });
            }
        });
    }

    /**
     * Adds address suggestions to the place field. If there is no key, typing still works.
     */
    private void setupPlacesAutocomplete() {
        String apiKey = readMapsApiKey();
        if (apiKey == null || apiKey.isEmpty()) {
            Log.e(TAG, "Places key is missing. Autocomplete will not run.");
            return;
        }

        try {
            if (!Places.isInitialized()) {
                Places.initialize(getApplicationContext(), apiKey);
                Log.d(TAG, "Places.initialize() completed before autocomplete requests.");
            }
        } catch (Exception e) {
            Log.e(TAG, "Places.initialize() failed", e);
            return;
        }
        placesClient = Places.createClient(this);
        placesAdapter = new PlacesAutocompleteAdapter(this, placesClient);
        placesAdapter.bindField(binding.editLocation);
        binding.editLocation.setAdapter(placesAdapter);

        binding.editLocation.setOnItemClickListener((parent, view, position, id) -> {
            AutocompletePrediction prediction = placesAdapter.getPrediction(position);
            if (prediction == null || placesClient == null) {
                return;
            }
            binding.inputLayoutLocation.setError(null);
            String chosenAddress = binding.editLocation.getText().toString();

            FetchPlaceRequest request = FetchPlaceRequest.builder(
                            prediction.getPlaceId(),
                            Arrays.asList(Place.Field.LAT_LNG, Place.Field.ADDRESS))
                    .setSessionToken(placesAdapter.getSessionToken())
                    .build();

            placesClient.fetchPlace(request)
                    .addOnSuccessListener(response -> {
                        placesAdapter.resetSessionToken();
                        LatLng latLng = response.getPlace().getLatLng();
                        if (latLng != null) {
                            placeMarker(latLng, chosenAddress);
                            if (googleMap != null) {
                                googleMap.animateCamera(CameraUpdateFactory
                                        .newLatLngZoom(latLng, DEFAULT_ZOOM));
                            }
                        }
                    })
                    .addOnFailureListener(e -> {
                        placesAdapter.resetSessionToken();
                        // Place not found yet; submit will try again
                    });
        });
    }

    /**
     * Reads the maps key from the app info.
     */
    @androidx.annotation.Nullable
    private String readMapsApiKey() {
        try {
            ApplicationInfo info = getPackageManager().getApplicationInfo(
                    getPackageName(), PackageManager.GET_META_DATA);
            return info.metaData != null
                    ? info.metaData.getString("com.google.android.geo.API_KEY")
                    : null;
        } catch (PackageManager.NameNotFoundException e) {
            return null;
        }
    }

    /**
     * Map is ready. Sets the starting view and places a pin when the user taps.
     */
    @Override
    public void onMapReady(@NonNull GoogleMap map) {
        this.googleMap = map;

        googleMap.getUiSettings().setZoomControlsEnabled(true);
        googleMap.getUiSettings().setScrollGesturesEnabled(true);

        // Start at the pin if there is one already, or at the default place
        googleMap.moveCamera(CameraUpdateFactory.newLatLngZoom(
                selectedLatLng != null ? selectedLatLng : DEFAULT_LOCATION, DEFAULT_ZOOM));
        if (selectedLatLng != null) {
            placeMarker(selectedLatLng, pinAddress);
        }

        // Show the blue location dot if allowed
        if (hasLocationPermission()) {
            try {
                googleMap.setMyLocationEnabled(true);
            } catch (SecurityException ignored) {
                // Permission was taken away
            }
        }

        // Tap to drop a pin and fill the address
        googleMap.setOnMapClickListener(latLng -> {
            placeMarker(latLng, null);
            reverseGeocode(latLng);
        });
    }

    /**
     * Checks if location is allowed.
     *
     * @return {@code true} if location is allowed
     */
    private boolean hasLocationPermission() {
        return ContextCompat.checkSelfPermission(this,
                Manifest.permission.ACCESS_FINE_LOCATION)
                == PackageManager.PERMISSION_GRANTED
                || ContextCompat.checkSelfPermission(this,
                Manifest.permission.ACCESS_COARSE_LOCATION)
                == PackageManager.PERMISSION_GRANTED;
    }

    /**
     * Gets the current place, drops a pin, and fills the address.
     */
    private void fetchCurrentLocation() {
        if (!hasLocationPermission()) {
            return;
        }

        Toast.makeText(this, R.string.msg_fetching_location, Toast.LENGTH_SHORT).show();

        try {
            CancellationTokenSource cancellationTokenSource = new CancellationTokenSource();
            fusedLocationClient.getCurrentLocation(
                    Priority.PRIORITY_HIGH_ACCURACY,
                    cancellationTokenSource.getToken()
            ).addOnSuccessListener(this, location -> {
                if (location != null) {
                    LatLng latLng = new LatLng(location.getLatitude(), location.getLongitude());
                    placeMarker(latLng, null);
                    reverseGeocode(latLng);

                    if (googleMap != null) {
                        googleMap.animateCamera(
                                CameraUpdateFactory.newLatLngZoom(latLng, DEFAULT_ZOOM));
                    }
                } else {
                    Toast.makeText(this,
                            R.string.msg_location_not_available,
                            Toast.LENGTH_SHORT).show();
                }
            }).addOnFailureListener(this, e -> {
                Toast.makeText(this,
                        R.string.msg_location_not_available,
                        Toast.LENGTH_SHORT).show();
            });
        } catch (SecurityException e) {
            Toast.makeText(this,
                    R.string.msg_location_permission_required,
                    Toast.LENGTH_SHORT).show();
        }
    }

    /**
     * Puts one pin on the map.
     *
     * @param latLng  where to put it
     * @param address the address text it stands for, if known
     */
    private void placeMarker(@NonNull LatLng latLng,
                             @androidx.annotation.Nullable String address) {
        selectedLatLng = latLng;
        pinAddress = address != null ? address.trim() : null;

        if (currentMarker != null) {
            currentMarker.remove();
        }
        if (googleMap != null) {
            currentMarker = googleMap.addMarker(
                    new MarkerOptions()
                            .position(latLng)
                            .title(getString(R.string.hint_item_location))
            );
            googleMap.animateCamera(CameraUpdateFactory.newLatLng(latLng));
        }
    }

    /**
     * True if the pin still stands for the written address. Details added after a comma
     * ("..., 2nd floor") keep the pin; any other change needs a new lookup.
     */
    private boolean pinMatches(@NonNull String location) {
        return selectedLatLng != null && !TextUtils.isEmpty(pinAddress)
                && (location.equals(pinAddress) || location.startsWith(pinAddress + ","));
    }

    private void clearPin() {
        selectedLatLng = null;
        pinAddress = null;
        if (currentMarker != null) {
            currentMarker.remove();
            currentMarker = null;
        }
    }

    /** Writes the address of the pin into the form. */
    private void showPinAddress(@NonNull String address) {
        binding.editLocation.setText(address, false);
        pinAddress = address.trim();
    }

    /**
     * Turns a pin into a street address.
     *
     * @param latLng the pin
     */
    private void reverseGeocode(@NonNull LatLng latLng) {
        Geocoder geocoder = new Geocoder(this, Locale.getDefault());
        try {
            List<Address> addresses = geocoder.getFromLocation(
                    latLng.latitude, latLng.longitude, 1);

            if (addresses != null && !addresses.isEmpty()) {
                Address address = addresses.get(0);

                // Join the address lines
                StringBuilder sb = new StringBuilder();
                for (int i = 0; i <= address.getMaxAddressLineIndex(); i++) {
                    if (i > 0) {
                        sb.append(", ");
                    }
                    sb.append(address.getAddressLine(i));
                }
                String addressText = sb.toString();

                showPinAddress(addressText);

                // Put the address on the pin
                if (currentMarker != null) {
                    currentMarker.setSnippet(addressText);
                }
            } else {
                showPinAddress(String.format(Locale.US, "%.6f, %.6f",
                        latLng.latitude, latLng.longitude));
                Toast.makeText(this,
                        R.string.msg_address_not_found,
                        Toast.LENGTH_SHORT).show();
            }
        } catch (IOException e) {
            // No address; show the numbers instead
            showPinAddress(String.format(Locale.US, "%.6f, %.6f",
                    latLng.latitude, latLng.longitude));
        }
    }

    // ---
    //  Lost or found
    // ---

    /**
     * Shows the question only for found reports.
     */
    private void setupReportTypeChips() {
        binding.chipGroupReportType.setOnCheckedStateChangeListener(
                (group, checkedIds) -> {
                    if (lockFoundType && !binding.chipTypeFound.isChecked()) {
                        binding.chipTypeFound.setChecked(true);
                    }
                    updateVerificationVisibility();
                });
        updateVerificationVisibility();
    }

    /**
     * "I found this" can only create a found report.
     */
    private void applyFoundTypeLock() {
        if (!lockFoundType) {
            return;
        }
        binding.chipTypeFound.setChecked(true);
        binding.chipTypeLost.setEnabled(false);
        if (getSupportActionBar() != null) {
            getSupportActionBar().setTitle(R.string.report_found_for_lost_title);
        }
        updateVerificationVisibility();
    }

    private void updateVerificationVisibility() {
        boolean isLost = binding.chipTypeLost.isChecked();
        binding.cardVerification.setVisibility(isLost ? View.GONE : View.VISIBLE);
        if (isLost) {
            binding.inputLayoutVerification.setError(null);
        }
    }

    private boolean isLostReport() {
        return binding.chipTypeLost.isChecked();
    }

    // ---
    //  Submit
    // ---

    /**
     * Sets the submit click.
     */
    private void setupSubmitButton() {
        binding.btnSubmitReport.setOnClickListener(v -> validateAndSubmit());
    }

    /**
     * Checks the form. If something is missing, it shows a small message.
     */
    private void validateAndSubmit() {
        String title = binding.editItemTitle.getText() != null
                ? binding.editItemTitle.getText().toString().trim() : "";
        String description = binding.editDescription.getText() != null
                ? binding.editDescription.getText().toString().trim() : "";
        String category = binding.dropdownCategory.getText() != null
                ? binding.dropdownCategory.getText().toString().trim() : "";
        String location = binding.editLocation.getText() != null
                ? binding.editLocation.getText().toString().trim() : "";

        if (TextUtils.isEmpty(title)) {
            binding.inputLayoutItemTitle.setError(getString(R.string.msg_enter_title));
            return;
        } else {
            binding.inputLayoutItemTitle.setError(null);
        }

        if (TextUtils.isEmpty(description)) {
            binding.inputLayoutDescription.setError(getString(R.string.msg_enter_description));
            return;
        } else {
            binding.inputLayoutDescription.setError(null);
        }

        if (TextUtils.isEmpty(category)) {
            binding.inputLayoutCategory.setError(getString(R.string.msg_select_category));
            return;
        } else {
            binding.inputLayoutCategory.setError(null);
        }

        if (TextUtils.isEmpty(location)) {
            binding.inputLayoutLocation.setError(getString(R.string.msg_select_location));
            return;
        } else {
            binding.inputLayoutLocation.setError(null);
        }

        final String verificationQuestion;
        if (!isLostReport()) {
            String question = binding.editVerification.getText() != null
                    ? binding.editVerification.getText().toString().trim() : "";
            if (TextUtils.isEmpty(question)) {
                binding.inputLayoutVerification.setError(getString(R.string.msg_enter_verification_question));
                return;
            }
            binding.inputLayoutVerification.setError(null);
            verificationQuestion = question;
        } else {
            binding.inputLayoutVerification.setError(null);
            verificationQuestion = "";
        }

        String authHeader = TokenManager.getAuthHeader(this);
        if (editingItemId != null && authHeader == null) {
            Toast.makeText(this, R.string.msg_login_to_submit_report, Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        String reportType = binding.chipTypeLost.isChecked() ? "Lost" : "Found";

        if (!pinMatches(location)) {
            // The address was changed by hand, so the old pin would be wrong.
            clearPin();
        }

        if (authHeader == null) {
            queueGuestReport(reportType, title, description, category,
                    location, verificationQuestion);
            return;
        }

        if (selectedLatLng != null) {
            // Pin already set.
            startUpload(authHeader, reportType, title, description,
                    category, location, verificationQuestion);
            return;
        }

        // No pin yet. Turn the typed address into a place first.
        setSubmitting(true);
        uploadExecutor.execute(() -> {
            LatLng resolved = forwardGeocode(location);
            runOnUiThread(() -> {
                if (resolved == null) {
                    if (editingItemId == null && !NetworkMonitor.isBackendAvailable(this)) {
                        // No network for the address. Save the typed text; place can wait.
                        uploadExecutor.execute(() -> saveReportOffline(
                                reportType, title, description, category,
                                location, verificationQuestion,
                                TokenManager.getUserId(ReportActivity.this)));
                        return;
                    }
                    setSubmitting(false);
                    binding.inputLayoutLocation.setError(
                            getString(R.string.msg_address_not_found_manual));
                    return;
                }
                binding.inputLayoutLocation.setError(null);
                placeMarker(resolved, location);
                if (googleMap != null) {
                    googleMap.animateCamera(
                            CameraUpdateFactory.newLatLngZoom(resolved, DEFAULT_ZOOM));
                }
                startUpload(authHeader, reportType, title, description,
                        category, location, verificationQuestion);
            });
        });
    }

    /**
     * Saves a report with no owner until the user signs in. Place is filled if possible.
     */
    private void queueGuestReport(String reportType, String title,
                                  String description, String category,
                                  String location, String verificationQuestion) {
        setSubmitting(true);
        uploadExecutor.execute(() -> {
            if (selectedLatLng == null) {
                LatLng resolved = forwardGeocode(location);
                if (resolved != null) {
                    selectedLatLng = resolved;
                }
            }
            saveReportOffline(reportType, title, description, category,
                    location, verificationQuestion, null);
        });
    }

    /**
     * Turns a typed address into a place.
     *
     * @param query the address
     * @return the place, or {@code null} if not found
     */
    @androidx.annotation.Nullable
    private LatLng forwardGeocode(@NonNull String query) {
        Geocoder geocoder = new Geocoder(this, Locale.getDefault());
        try {
            List<Address> results = geocoder.getFromLocationName(query, 1);
            if (results != null && !results.isEmpty()) {
                Address address = results.get(0);
                return new LatLng(address.getLatitude(), address.getLongitude());
            }
        } catch (IOException ignored) {
            // Could not find the place
        }
        return null;
    }

    /**
     * Uploads the photo if there is one, then sends the report. Needs a pin.
     */
    private void startUpload(String authHeader, String reportType, String title,
                             String description, String category, String location,
                             String verificationQuestion) {
        setSubmitting(true);

        uploadExecutor.execute(() -> {
            String userId = TokenManager.getUserId(ReportActivity.this);

            // No connection. Save locally and send later.
            if (editingItemId == null && !NetworkMonitor.isBackendAvailable(this)) {
                saveReportOffline(reportType, title, description, category,
                        location, verificationQuestion, userId);
                return;
            }

            String imageUrl = null;
            if (selectedImageUri != null) {
                if (userId == null) {
                    runOnUiThread(() -> {
                        setSubmitting(false);
                        Toast.makeText(this,
                                R.string.msg_report_failed, Toast.LENGTH_SHORT).show();
                    });
                    return;
                }
                try {
                    imageUrl = ImageUploadService.uploadImage(
                            getApplicationContext(), selectedImageUri, userId);
                } catch (IOException e) {
                    Log.e(TAG, "Firebase image upload failed uri=" + selectedImageUri, e);
                    if (editingItemId == null && !NetworkMonitor.isBackendAvailable(this)) {
                        // Connection dropped. Save locally instead.
                        saveReportOffline(reportType, title, description, category,
                                location, verificationQuestion, userId);
                        return;
                    }
                    String detail = e.getMessage() != null
                            ? e.getMessage()
                            : getString(R.string.msg_image_upload_failed);
                    runOnUiThread(() -> {
                        setSubmitting(false);
                        Toast.makeText(this, detail, Toast.LENGTH_LONG).show();
                    });
                    return;
                }
            }

            Item item = buildItem(reportType, title, description, category,
                    location, verificationQuestion,
                    imageUrl != null ? imageUrl : existingImageUrl);

            String finalImageUrl = imageUrl != null ? imageUrl : existingImageUrl;
            runOnUiThread(() -> submitItemToBackend(authHeader, item, finalImageUrl));
        });
    }

    /**
     * Builds the report from the form. Offline reports may have no pin yet.
     */
    private Item buildItem(String reportType, String title, String description,
                           String category, String location,
                           String verificationQuestion,
                           @androidx.annotation.Nullable String imageUrl) {
        Item item = new Item();
        item.setTitle(title);
        item.setDescription(description);
        item.setCategory(category);
        item.setLocation(location);
        item.setType(reportType);
        item.setVerificationQuestion(verificationQuestion);
        item.setImageUrl(imageUrl);
        if (selectedLatLng != null) {
            item.setLatitude(selectedLatLng.latitude);
            item.setLongitude(selectedLatLng.longitude);
        }
        if (!TextUtils.isEmpty(targetLostReportId)) {
            item.setTargetLostReportId(targetLostReportId);
        }
        return item;
    }

    /**
     * Saves the report locally, with a copy of the photo, to send later.
     */
    private void saveReportOffline(String reportType, String title,
                                   String description, String category,
                                   String location, String verificationQuestion,
                                   @androidx.annotation.Nullable String userId) {
        Item item = buildItem(reportType, title, description, category,
                location, verificationQuestion, existingImageUrl);
        try {
            PendingReportStore.enqueue(
                    getApplicationContext(), item, selectedImageUri, userId);
            runOnUiThread(this::finishAfterOfflineSave);
        } catch (IOException e) {
            Log.e(TAG, "Could not save report offline", e);
            runOnUiThread(() -> {
                setSubmitting(false);
                Toast.makeText(this,
                        R.string.msg_report_failed, Toast.LENGTH_SHORT).show();
            });
        }
    }

    /**
     * Shows a saved message, then leaves. The report will send later.
     */
    private void finishAfterOfflineSave() {
        setSubmitting(false);
        notifyTargetedFoundSubmitted();
        Toast.makeText(getApplicationContext(),
                R.string.msg_report_saved, Toast.LENGTH_LONG).show();
        // Closes the app. Android does not allow setResult together with this.
        finishAffinity();
    }

    /**
     * Tells details and the dashboard this lost item already has a found report.
     */
    private void notifyTargetedFoundSubmitted() {
        if (editingItemId == null && !TextUtils.isEmpty(targetLostReportId)) {
            AppStateEvents.markItemInteracted(targetLostReportId);
        }
    }

    private void submitItemToBackend(String authHeader, Item item, String imageUrl) {
        Call<Item> call = editingItemId != null
                ? apiService.updateItem(authHeader, editingItemId, item)
                : apiService.createItem(authHeader, item);

        call.enqueue(new Callback<Item>() {
            @Override
            public void onResponse(@NonNull Call<Item> call, @NonNull Response<Item> response) {
                setSubmitting(false);
                if (response.isSuccessful()) {
                    int message = editingItemId != null
                            ? R.string.msg_report_updated
                            : R.string.msg_report_submitted;
                    Toast.makeText(ReportActivity.this, message, Toast.LENGTH_SHORT).show();
                    notifyTargetedFoundSubmitted();
                    setResult(RESULT_OK);
                    finish();
                } else {
                    if (response.code() == 401) {
                        onSessionEnded(item);
                        return;
                    }
                    if (response.code() == 409 && editingItemId != null) {
                        Toast.makeText(ReportActivity.this,
                                R.string.msg_report_edit_conflict, Toast.LENGTH_LONG).show();
                        return;
                    }
                    if (editingItemId == null
                            && !NetworkMonitor.isBackendAvailable(ReportActivity.this)) {
                        uploadExecutor.execute(() -> {
                            try {
                                PendingReportStore.enqueue(
                                        getApplicationContext(), item, selectedImageUri,
                                        TokenManager.getUserId(ReportActivity.this));
                                runOnUiThread(ReportActivity.this::finishAfterOfflineSave);
                            } catch (IOException e) {
                                Log.e(TAG, "Could not queue report after gateway failure", e);
                                runOnUiThread(() -> {
                                    setSubmitting(false);
                                    ConnectionToasts.showIfOnline(ReportActivity.this,
                                            R.string.msg_report_failed, Toast.LENGTH_SHORT);
                                });
                            }
                        });
                        return;
                    }
                    ConnectionToasts.showIfOnline(ReportActivity.this,
                            R.string.msg_report_failed, Toast.LENGTH_SHORT);
                }
            }

            @Override
            public void onFailure(@NonNull Call<Item> call, @NonNull Throwable t) {
                // Connection dropped. Save new reports locally.
                if (editingItemId == null && !NetworkMonitor.isBackendAvailable(ReportActivity.this)) {
                    Log.w(TAG, "Create failed offline; queueing report locally", t);
                    uploadExecutor.execute(() -> {
                        try {
                            PendingReportStore.enqueue(
                                    getApplicationContext(), item, selectedImageUri,
                                    TokenManager.getUserId(ReportActivity.this));
                            runOnUiThread(ReportActivity.this::finishAfterOfflineSave);
                        } catch (IOException e) {
                            Log.e(TAG, "Could not queue report after failure", e);
                            runOnUiThread(() -> {
                                setSubmitting(false);
                                ConnectionToasts.showIfOnline(ReportActivity.this,
                                        R.string.msg_report_failed, Toast.LENGTH_SHORT);
                            });
                        }
                    });
                    return;
                }
                setSubmitting(false);
                ConnectionToasts.showIfOnline(ReportActivity.this,
                        R.string.msg_report_failed, Toast.LENGTH_SHORT);
            }
        });
    }

    /**
     * The sign-in is no longer valid. A new report is kept and sent after the next
     * sign-in; the screen behind this one then asks the user to sign in.
     */
    private void onSessionEnded(@NonNull Item item) {
        if (editingItemId != null) {
            Toast.makeText(this, R.string.msg_session_expired, Toast.LENGTH_LONG).show();
            return;
        }
        setSubmitting(true);
        uploadExecutor.execute(() -> {
            try {
                PendingReportStore.enqueue(getApplicationContext(), item, selectedImageUri,
                        TokenManager.getUserId(this));
                runOnUiThread(() -> {
                    Toast.makeText(getApplicationContext(),
                            R.string.msg_report_saved_sign_in, Toast.LENGTH_LONG).show();
                    notifyTargetedFoundSubmitted();
                    setResult(RESULT_OK);
                    finish();
                });
            } catch (IOException e) {
                Log.e(TAG, "Could not save report after the session ended", e);
                runOnUiThread(() -> {
                    setSubmitting(false);
                    Toast.makeText(this,
                            R.string.msg_report_failed, Toast.LENGTH_SHORT).show();
                });
            }
        });
    }

    private void setSubmitting(boolean submitting) {
        binding.btnSubmitReport.setEnabled(!submitting);
        binding.btnSubmitReport.setText(submitting
                ? getString(R.string.msg_submitting_report)
                : getString(R.string.btn_submit_report));
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        uploadExecutor.shutdownNow();
    }

    // ---
    //  Back
    // ---

    @Override
    public boolean onSupportNavigateUp() {
        getOnBackPressedDispatcher().onBackPressed();
        return true;
    }
}
