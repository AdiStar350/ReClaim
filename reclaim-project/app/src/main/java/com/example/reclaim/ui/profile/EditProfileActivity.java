package com.example.reclaim.ui.profile;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Bundle;
import android.text.TextUtils;
import android.util.Log;
import android.util.Patterns;
import android.view.View;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.content.FileProvider;
import androidx.core.os.BundleCompat;

import com.bumptech.glide.Glide;
import com.example.reclaim.R;
import com.example.reclaim.util.ConnectionToasts;
import com.example.reclaim.databinding.ActivityEditProfileBinding;
import com.example.reclaim.model.User;
import com.example.reclaim.network.ChangeEmailRequest;
import com.example.reclaim.network.ReClaimApiService;
import com.example.reclaim.network.RetrofitClient;
import com.example.reclaim.network.TokenManager;
import com.example.reclaim.network.UpdateProfileRequest;
import com.example.reclaim.storage.ImageUploadService;
import com.example.reclaim.ui.auth.VerifyOtpActivity;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.textfield.TextInputEditText;

import java.io.File;
import java.io.IOException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

/**
 * Edit name, email, phone, and photo. A new email is saved only after its code is entered.
 */
public class EditProfileActivity extends AppCompatActivity {

    private static final String TAG = "EditProfile";
    private static final String STATE_SELECTED_IMAGE = "state_selected_image";
    private static final String STATE_CAMERA_IMAGE = "state_camera_image";
    private static final String STATE_FORM_FILLED = "state_form_filled";

    private ActivityEditProfileBinding binding;
    private ReClaimApiService apiService;
    private User currentUser;
    /** True once the fields hold the saved profile. They then belong to the user. */
    private boolean formFilled;
    private final ExecutorService uploadExecutor = Executors.newSingleThreadExecutor();

    /** Photo url already saved for this user, if any. */
    @Nullable
    private String existingProfilePictureUrl;

    /** New photo waiting to upload on save, if any. */
    @Nullable
    private Uri selectedImageUri;

    /** Where the camera saves the next photo. */
    @Nullable
    private Uri cameraImageUri;

    /**
     * Opens the camera. {@code true} if a photo was saved to {@link #cameraImageUri}.
     */
    private final ActivityResultLauncher<Uri> cameraLauncher =
            registerForActivityResult(new ActivityResultContracts.TakePicture(), success -> {
                if (success && cameraImageUri != null) {
                    selectedImageUri = cameraImageUri;
                    showAvatar(cameraImageUri);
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
                            R.string.msg_camera_permission_required, Toast.LENGTH_SHORT).show();
                }
            });

    /**
     * Picks a photo from the gallery and shows a preview.
     */
    private final ActivityResultLauncher<String> galleryLauncher =
            registerForActivityResult(new ActivityResultContracts.GetContent(), uri -> {
                if (uri != null) {
                    selectedImageUri = uri;
                    showAvatar(uri);
                }
            });

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityEditProfileBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        apiService = RetrofitClient.getApiService();
        binding.toolbarEditProfile.setNavigationOnClickListener(v -> getOnBackPressedDispatcher().onBackPressed());
        binding.btnSaveProfile.setOnClickListener(v -> saveProfile());

        View.OnClickListener pickPhoto = v -> showImageChooserDialog();
        binding.cardAvatar.setOnClickListener(pickPhoto);
        binding.btnChangePhoto.setOnClickListener(pickPhoto);

        if (savedInstanceState != null) {
            restoreState(savedInstanceState);
        }
        loadProfile();
    }

    /** Keeps the photo and edits when the phone is turned. */
    private void restoreState(@NonNull Bundle state) {
        formFilled = state.getBoolean(STATE_FORM_FILLED);
        cameraImageUri = BundleCompat.getParcelable(state, STATE_CAMERA_IMAGE, Uri.class);
        selectedImageUri = BundleCompat.getParcelable(state, STATE_SELECTED_IMAGE, Uri.class);
        if (selectedImageUri != null) {
            showAvatar(selectedImageUri);
        }
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putBoolean(STATE_FORM_FILLED, formFilled);
        outState.putParcelable(STATE_CAMERA_IMAGE, cameraImageUri);
        outState.putParcelable(STATE_SELECTED_IMAGE, selectedImageUri);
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
                        galleryLauncher.launch("image/*");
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
        File imageFile = new File(imageDir, "profile_" + System.currentTimeMillis() + ".jpg");
        cameraImageUri = FileProvider.getUriForFile(
                this, getPackageName() + ".fileprovider", imageFile);
        cameraLauncher.launch(cameraImageUri);
    }

    private void loadProfile() {
        String authHeader = TokenManager.getAuthHeader(this);
        if (authHeader == null) {
            return;
        }

        setSaving(true);
        apiService.getCurrentUser(authHeader).enqueue(new Callback<User>() {
            @Override
            public void onResponse(@NonNull Call<User> call, @NonNull Response<User> response) {
                setSaving(false);
                if (response.isSuccessful() && response.body() != null) {
                    currentUser = response.body();
                    if (!formFilled) {
                        binding.editName.setText(currentUser.getName());
                        binding.editEmail.setText(currentUser.getEmail());
                        binding.editPhone.setText(currentUser.getPhoneNumber());
                        formFilled = true;
                    }
                    existingProfilePictureUrl = currentUser.getProfilePictureUrl();
                    if (selectedImageUri == null
                            && !TextUtils.isEmpty(existingProfilePictureUrl)) {
                        showAvatar(existingProfilePictureUrl);
                    }
                } else {
                    Toast.makeText(EditProfileActivity.this,
                            R.string.msg_profile_load_failed, Toast.LENGTH_SHORT).show();
                }
            }

            @Override
            public void onFailure(@NonNull Call<User> call, @NonNull Throwable t) {
                setSaving(false);
                ConnectionToasts.showIfOnline(EditProfileActivity.this,
                        R.string.msg_profile_load_failed, Toast.LENGTH_SHORT);
            }
        });
    }

    private void saveProfile() {
        if (currentUser == null) {
            return;
        }

        String name = textOf(binding.editName);
        String email = textOf(binding.editEmail);
        String phone = textOf(binding.editPhone);

        if (TextUtils.isEmpty(name)) {
            binding.inputLayoutName.setError(getString(R.string.msg_name_required));
            return;
        }
        binding.inputLayoutName.setError(null);

        if (!Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
            binding.inputLayoutEmail.setError(getString(R.string.msg_enter_valid_email));
            return;
        }
        binding.inputLayoutEmail.setError(null);

        String authHeader = TokenManager.getAuthHeader(this);
        if (authHeader == null) {
            return;
        }

        setSaving(true);

        // Upload a new photo first. Otherwise keep the one already saved.
        if (selectedImageUri != null) {
            uploadAvatarThenSave(authHeader, name, email, phone, selectedImageUri);
        } else {
            submitProfile(authHeader, name, email, phone, existingProfilePictureUrl);
        }
    }

    /**
     * Uploads the photo, then saves the profile with the new url.
     */
    private void uploadAvatarThenSave(@NonNull String authHeader, @NonNull String name,
                                      @NonNull String email, @NonNull String phone,
                                      @NonNull Uri imageUri) {
        String userId = TokenManager.getUserId(this);
        if (userId == null) {
            setSaving(false);
            Toast.makeText(this, R.string.msg_profile_update_failed, Toast.LENGTH_SHORT).show();
            return;
        }

        uploadExecutor.execute(() -> {
            String uploadedUrl;
            try {
                uploadedUrl = ImageUploadService.uploadImage(
                        getApplicationContext(), imageUri, userId,
                        ImageUploadService.FOLDER_PROFILES);
            } catch (IOException e) {
                Log.e(TAG, "Profile picture upload failed uri=" + imageUri, e);
                String detail = e.getMessage() != null
                        ? e.getMessage()
                        : getString(R.string.msg_image_upload_failed);
                runOnUiThread(() -> {
                    setSaving(false);
                    Toast.makeText(EditProfileActivity.this, detail, Toast.LENGTH_LONG).show();
                });
                return;
            }
            runOnUiThread(() -> submitProfile(authHeader, name, email, phone, uploadedUrl));
        });
    }

    private void submitProfile(@NonNull String authHeader, @NonNull String name,
                               @NonNull String email, @NonNull String phone,
                               @Nullable String profilePictureUrl) {
        // The server refuses a new email here; it goes through the code screen below.
        UpdateProfileRequest request = new UpdateProfileRequest(
                name, currentUser.getEmail(), phone, profilePictureUrl);
        apiService.updateCurrentUser(authHeader, request).enqueue(new Callback<User>() {
            @Override
            public void onResponse(@NonNull Call<User> call, @NonNull Response<User> response) {
                if (response.isSuccessful() && response.body() != null) {
                    currentUser = response.body();
                    existingProfilePictureUrl = currentUser.getProfilePictureUrl();
                    selectedImageUri = null;
                    setResult(RESULT_OK);
                    if (!email.equalsIgnoreCase(currentUser.getEmail())) {
                        sendEmailCode(authHeader, email);
                        return;
                    }
                    setSaving(false);
                    Toast.makeText(EditProfileActivity.this,
                            R.string.msg_profile_updated, Toast.LENGTH_SHORT).show();
                    finish();
                } else {
                    setSaving(false);
                    Toast.makeText(EditProfileActivity.this,
                            R.string.msg_profile_update_failed, Toast.LENGTH_SHORT).show();
                }
            }

            @Override
            public void onFailure(@NonNull Call<User> call, @NonNull Throwable t) {
                setSaving(false);
                Toast.makeText(EditProfileActivity.this,
                        R.string.msg_profile_update_failed, Toast.LENGTH_SHORT).show();
            }
        });
    }

    /**
     * Emails a code to the new address, then opens the screen to enter it.
     * The other changes are already saved at this point.
     */
    private void sendEmailCode(@NonNull String authHeader, @NonNull String newEmail) {
        apiService.sendEmailChangeOtp(authHeader, new ChangeEmailRequest(newEmail))
                .enqueue(new Callback<Void>() {
                    @Override
                    public void onResponse(@NonNull Call<Void> call,
                                           @NonNull Response<Void> response) {
                        setSaving(false);
                        if (response.isSuccessful()) {
                            Toast.makeText(EditProfileActivity.this,
                                    R.string.msg_otp_sent, Toast.LENGTH_SHORT).show();
                            Intent intent = new Intent(EditProfileActivity.this,
                                    VerifyOtpActivity.class);
                            intent.putExtra(VerifyOtpActivity.EXTRA_EMAIL, newEmail);
                            intent.putExtra(VerifyOtpActivity.EXTRA_MODE,
                                    VerifyOtpActivity.MODE_EMAIL_CHANGE);
                            startActivity(intent);
                            finish();
                        } else if (response.code() == 409) {
                            binding.inputLayoutEmail.setError(
                                    getString(R.string.msg_email_taken));
                        } else if (response.code() == 429) {
                            Toast.makeText(EditProfileActivity.this,
                                    R.string.msg_code_wait, Toast.LENGTH_LONG).show();
                        } else {
                            Toast.makeText(EditProfileActivity.this,
                                    R.string.msg_otp_send_failed, Toast.LENGTH_LONG).show();
                        }
                    }

                    @Override
                    public void onFailure(@NonNull Call<Void> call, @NonNull Throwable t) {
                        setSaving(false);
                        ConnectionToasts.showIfOnline(EditProfileActivity.this,
                                R.string.msg_otp_send_failed, Toast.LENGTH_LONG);
                    }
                });
    }

    private void setSaving(boolean saving) {
        binding.progress.setVisibility(saving ? View.VISIBLE : View.GONE);
        binding.btnSaveProfile.setEnabled(!saving);
        binding.btnChangePhoto.setEnabled(!saving);
        binding.cardAvatar.setEnabled(!saving);
    }

    /**
     * Shows the photo as a round avatar.
     *
     * @param model the image to show
     */
    private void showAvatar(@NonNull Object model) {
        binding.imageProfileAvatar.setPadding(0, 0, 0, 0);
        binding.imageProfileAvatar.setImageTintList(null);
        Glide.with(this)
                .load(model)
                .circleCrop()
                .placeholder(R.drawable.ic_settings_person)
                .error(R.drawable.ic_settings_person)
                .into(binding.imageProfileAvatar);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        uploadExecutor.shutdownNow();
    }

    @NonNull
    private static String textOf(@Nullable TextInputEditText editText) {
        if (editText == null || editText.getText() == null) {
            return "";
        }
        return editText.getText().toString().trim();
    }
}
