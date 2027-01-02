package com.example.reclaim.ui.auth;

import android.content.Intent;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.View;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.StringRes;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.view.WindowCompat;

import com.example.reclaim.R;
import com.example.reclaim.databinding.ActivityVerifyOtpBinding;
import com.example.reclaim.model.User;
import com.example.reclaim.network.ChangeEmailRequest;
import com.example.reclaim.network.ForgotPasswordRequest;
import com.example.reclaim.network.LoginResponse;
import com.example.reclaim.network.ReClaimApiService;
import com.example.reclaim.network.ResendOtpRequest;
import com.example.reclaim.network.ResetTokenResponse;
import com.example.reclaim.network.RetrofitClient;
import com.example.reclaim.network.TokenManager;
import com.example.reclaim.network.VerifyOtpRequest;
import com.example.reclaim.ui.dashboard.DashboardActivity;
import com.example.reclaim.util.ConnectionToasts;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

/**
 * Enter a code sent by email. Used for sign-up (creates the account and opens home),
 * password reset (goes on to {@link ResetPasswordActivity}), and a new profile email.
 */
public class VerifyOtpActivity extends AppCompatActivity {

    public static final String EXTRA_EMAIL = "extra_email";
    public static final String EXTRA_MODE = "extra_mode";
    public static final String MODE_REGISTER = "register";
    public static final String MODE_RESET = "reset";
    public static final String MODE_EMAIL_CHANGE = "email_change";

    private ActivityVerifyOtpBinding binding;
    private ReClaimApiService apiService;
    private String email;
    private String mode;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);

        binding = ActivityVerifyOtpBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        apiService = RetrofitClient.getApiService();
        email = getIntent().getStringExtra(EXTRA_EMAIL);
        mode = getIntent().getStringExtra(EXTRA_MODE);
        if (mode == null) {
            mode = MODE_REGISTER;
        }

        if (TextUtils.isEmpty(email)) {
            Toast.makeText(this, R.string.error_generic, Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        boolean isReset = MODE_RESET.equals(mode);
        int subtitleRes = isReset ? R.string.verify_subtitle_reset : R.string.verify_subtitle;
        binding.textVerifySubtitle.setText(getString(subtitleRes, email));
        binding.btnVerify.setText(verifyButtonText());

        binding.toolbarVerify.setNavigationOnClickListener(
                v -> getOnBackPressedDispatcher().onBackPressed());
        binding.btnVerify.setOnClickListener(v -> attemptVerify());
        binding.btnResendCode.setOnClickListener(v -> resendCode());
    }

    private void attemptVerify() {
        binding.inputLayoutOtp.setError(null);

        String code = binding.editOtp.getText() != null
                ? binding.editOtp.getText().toString().trim() : "";

        if (code.length() != 6) {
            binding.inputLayoutOtp.setError(getString(R.string.msg_otp_required));
            binding.editOtp.requestFocus();
            return;
        }

        if (MODE_RESET.equals(mode)) {
            verifyResetCode(code);
        } else if (MODE_EMAIL_CHANGE.equals(mode)) {
            verifyNewEmail(code);
        } else {
            verifyRegistrationCode(code);
        }
    }

    private void verifyRegistrationCode(String code) {
        setLoading(true);
        apiService.verifyRegistrationOtp(new VerifyOtpRequest(email, code))
                .enqueue(new Callback<LoginResponse>() {
                    @Override
                    public void onResponse(@NonNull Call<LoginResponse> call,
                                           @NonNull Response<LoginResponse> response) {
                        setLoading(false);
                        if (response.isSuccessful() && response.body() != null
                                && !TextUtils.isEmpty(response.body().getToken())) {
                            TokenManager.saveToken(VerifyOtpActivity.this,
                                    response.body().getToken());
                            Toast.makeText(VerifyOtpActivity.this,
                                    R.string.msg_registration_complete,
                                    Toast.LENGTH_LONG).show();
                            navigateToDashboard();
                        } else {
                            handleVerifyError(response.code());
                        }
                    }

                    @Override
                    public void onFailure(@NonNull Call<LoginResponse> call,
                                          @NonNull Throwable t) {
                        setLoading(false);
                        ConnectionToasts.showIfOnline(VerifyOtpActivity.this,
                                getString(R.string.msg_network_error, t.getLocalizedMessage()),
                                Toast.LENGTH_LONG);
                    }
                });
    }

    private void verifyResetCode(String code) {
        setLoading(true);
        apiService.verifyPasswordResetOtp(new VerifyOtpRequest(email, code))
                .enqueue(new Callback<ResetTokenResponse>() {
                    @Override
                    public void onResponse(@NonNull Call<ResetTokenResponse> call,
                                           @NonNull Response<ResetTokenResponse> response) {
                        setLoading(false);
                        if (response.isSuccessful() && response.body() != null
                                && !TextUtils.isEmpty(response.body().getResetToken())) {
                            Intent intent = new Intent(VerifyOtpActivity.this,
                                    ResetPasswordActivity.class);
                            intent.putExtra(ResetPasswordActivity.EXTRA_EMAIL, email);
                            intent.putExtra(ResetPasswordActivity.EXTRA_RESET_TOKEN,
                                    response.body().getResetToken());
                            startActivity(intent);
                        } else {
                            handleVerifyError(response.code());
                        }
                    }

                    @Override
                    public void onFailure(@NonNull Call<ResetTokenResponse> call,
                                          @NonNull Throwable t) {
                        setLoading(false);
                        ConnectionToasts.showIfOnline(VerifyOtpActivity.this,
                                getString(R.string.msg_network_error, t.getLocalizedMessage()),
                                Toast.LENGTH_LONG);
                    }
                });
    }

    private void verifyNewEmail(String code) {
        String authHeader = TokenManager.getAuthHeader(this);
        if (authHeader == null) {
            finish();
            return;
        }
        setLoading(true);
        apiService.verifyEmailChangeOtp(authHeader, new VerifyOtpRequest(email, code))
                .enqueue(new Callback<User>() {
                    @Override
                    public void onResponse(@NonNull Call<User> call,
                                           @NonNull Response<User> response) {
                        setLoading(false);
                        if (response.isSuccessful()) {
                            Toast.makeText(VerifyOtpActivity.this,
                                    R.string.msg_email_updated, Toast.LENGTH_SHORT).show();
                            finish();
                        } else {
                            handleVerifyError(response.code());
                        }
                    }

                    @Override
                    public void onFailure(@NonNull Call<User> call, @NonNull Throwable t) {
                        setLoading(false);
                        ConnectionToasts.showIfOnline(VerifyOtpActivity.this,
                                getString(R.string.msg_network_error, t.getLocalizedMessage()),
                                Toast.LENGTH_LONG);
                    }
                });
    }

    private void handleVerifyError(int statusCode) {
        int messageRes;
        switch (statusCode) {
            case 400:
                messageRes = R.string.msg_otp_invalid;
                break;
            case 401:
                messageRes = R.string.msg_session_expired;
                break;
            case 409:
                messageRes = R.string.msg_email_taken;
                break;
            case 410:
                messageRes = R.string.msg_otp_expired;
                break;
            case 429:
                messageRes = R.string.msg_otp_too_many;
                break;
            default:
                // Not about the code, so do not blame it.
                ConnectionToasts.showIfOnline(this, statusCode >= 500
                        ? R.string.msg_server_error
                        : R.string.error_generic, Toast.LENGTH_LONG);
                return;
        }
        binding.inputLayoutOtp.setError(getString(messageRes));
    }

    private void resendCode() {
        String authHeader = TokenManager.getAuthHeader(this);
        if (MODE_EMAIL_CHANGE.equals(mode) && authHeader == null) {
            finish();
            return;
        }
        setLoading(true);
        Callback<Void> callback = new Callback<Void>() {
            @Override
            public void onResponse(@NonNull Call<Void> call,
                                   @NonNull Response<Void> response) {
                setLoading(false);
                if (response.isSuccessful()) {
                    Toast.makeText(VerifyOtpActivity.this,
                            R.string.msg_otp_sent, Toast.LENGTH_SHORT).show();
                } else {
                    int msg = R.string.error_generic;
                    if (response.code() == 429) {
                        msg = R.string.msg_code_wait;
                    } else if (response.code() == 500) {
                        // The code email could not be sent.
                        msg = R.string.msg_otp_send_failed;
                    }
                    ConnectionToasts.showIfOnline(VerifyOtpActivity.this, msg, Toast.LENGTH_LONG);
                }
            }

            @Override
            public void onFailure(@NonNull Call<Void> call, @NonNull Throwable t) {
                setLoading(false);
                ConnectionToasts.showIfOnline(VerifyOtpActivity.this,
                        getString(R.string.msg_network_error, t.getLocalizedMessage()),
                        Toast.LENGTH_LONG);
            }
        };

        if (MODE_RESET.equals(mode)) {
            apiService.sendPasswordResetOtp(new ForgotPasswordRequest(email)).enqueue(callback);
        } else if (MODE_EMAIL_CHANGE.equals(mode)) {
            apiService.sendEmailChangeOtp(authHeader, new ChangeEmailRequest(email))
                    .enqueue(callback);
        } else {
            apiService.resendRegistrationOtp(new ResendOtpRequest(email)).enqueue(callback);
        }
    }

    private void setLoading(boolean loading) {
        binding.progress.setVisibility(loading ? View.VISIBLE : View.GONE);
        binding.btnVerify.setEnabled(!loading);
        binding.btnResendCode.setEnabled(!loading);
        binding.editOtp.setEnabled(!loading);
        binding.btnVerify.setText(loading ? R.string.btn_please_wait : verifyButtonText());
    }

    @StringRes
    private int verifyButtonText() {
        if (MODE_RESET.equals(mode)) {
            return R.string.btn_continue;
        }
        return MODE_EMAIL_CHANGE.equals(mode) ? R.string.btn_confirm_email : R.string.btn_verify;
    }

    private void navigateToDashboard() {
        Intent intent = new Intent(this, DashboardActivity.class);
        intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(intent);
        finish();
    }
}
