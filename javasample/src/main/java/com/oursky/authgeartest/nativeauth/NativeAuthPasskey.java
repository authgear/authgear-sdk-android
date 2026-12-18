package com.oursky.authgeartest.nativeauth;

import android.app.Activity;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.credentials.CreateCredentialResponse;
import androidx.credentials.CreatePublicKeyCredentialRequest;
import androidx.credentials.CreatePublicKeyCredentialResponse;
import androidx.credentials.Credential;
import androidx.credentials.CredentialManager;
import androidx.credentials.CredentialManagerCallback;
import androidx.credentials.GetCredentialRequest;
import androidx.credentials.GetCredentialResponse;
import androidx.credentials.GetPublicKeyCredentialOption;
import androidx.credentials.PublicKeyCredential;
import androidx.credentials.exceptions.CreateCredentialCancellationException;
import androidx.credentials.exceptions.CreateCredentialException;
import androidx.credentials.exceptions.GetCredentialCancellationException;
import androidx.credentials.exceptions.GetCredentialException;


import org.json.JSONException;
import org.json.JSONObject;

// Passkeys for the Authflow steps `primary_passkey` and `prompt_create_passkey`.
//
// The SDK gives the WebAuthn options of the step as JSON, and takes the credential as the
// input of the step. The app runs Credential Manager in between.
//
// The sheet works only when:
// - `http.public_origin` is on a custom domain, not a default domain of Authgear, and
// - the app is listed in `x_native_apps` of the client, so that the server serves
//   /.well-known/assetlinks.json for it.
// See "Passkey in a WebView" in docs/specs/passkey-webview.md of authgear-server.
//
// Without the config below, and the passkey steps in NativeAuthEmailPasswordFlow.java,
// the flow has no passkey step and the app does not show one.
//
// Add this to the project config of NativeAuthActivity.java, and to the client:
//
// authentication:
//   # Both lists need passkey, and it comes last so that no flow asks for one first.
//   identities: [login_id, anonymous, passkey]
//   primary_authenticators: [password, oob_otp_email, oob_otp_sms, passkey]
// oauth:
//   clients:
//   - client_id: <the client of this app>
//     x_native_apps:
//     - platform: android
//       # com.authgear.sdk.exampleapp.android.app2 for the app2 flavor.
//       package_name: com.authgear.sdk.exampleapp.android
//       sha256_cert_fingerprints:
//       - <the SHA-256 fingerprint of the certificate that signs the app>
final class NativeAuthPasskey {
    /** The user closed the sheet. The example does not throw the SDK's exceptions, so this is its own. */
    static final class PasskeyCancelledException extends Exception {
        PasskeyCancelledException(Throwable cause) {
            super(cause);
        }
    }

    /** The credential as the WebAuthn JSON that the flow takes as input, or why there is none. */
    interface Callback {
        void onSuccess(JSONObject credential);

        void onFailed(Throwable throwable);
    }

    private NativeAuthPasskey() {
    }

    /** Signs in with a passkey. `requestOptions` is `request_options` of the `primary_passkey` option. */
    static void get(Activity activity, JSONObject requestOptions, Callback callback) {
        GetPublicKeyCredentialOption option;
        try {
            // Credential Manager takes the `publicKey` of the options, not the `{"publicKey": ...}` around it.
            option = new GetPublicKeyCredentialOption(requestOptions.getJSONObject("publicKey").toString());
        } catch (JSONException e) {
            callback.onFailed(e);
            return;
        }
        GetCredentialRequest request = new GetCredentialRequest.Builder().addCredentialOption(option).build();
        CredentialManager.create(activity).getCredentialAsync(activity, request, null,
                ContextCompat.getMainExecutor(activity),
                new CredentialManagerCallback<GetCredentialResponse, GetCredentialException>() {
                    @Override
                    public void onResult(GetCredentialResponse result) {
                        Credential credential = result.getCredential();
                        if (!(credential instanceof PublicKeyCredential)) {
                            callback.onFailed(new IllegalStateException("The system returned an unexpected credential"));
                            return;
                        }
                        try {
                            callback.onSuccess(new JSONObject(((PublicKeyCredential) credential).getAuthenticationResponseJson()));
                        } catch (JSONException e) {
                            callback.onFailed(e);
                        }
                    }

                    @Override
                    public void onError(@NonNull GetCredentialException e) {
                        // Closing the sheet is not an error of the flow.
                        callback.onFailed(e instanceof GetCredentialCancellationException ? new PasskeyCancelledException(e) : e);
                    }
                });
    }

    /** Creates a passkey. `creationOptions` is `creation_options` of the `prompt_create_passkey` step. */
    static void create(Activity activity, JSONObject creationOptions, Callback callback) {
        CreatePublicKeyCredentialRequest request;
        try {
            request = new CreatePublicKeyCredentialRequest(creationOptions.getJSONObject("publicKey").toString());
        } catch (JSONException e) {
            callback.onFailed(e);
            return;
        }
        CredentialManager.create(activity).createCredentialAsync(activity, request, null,
                ContextCompat.getMainExecutor(activity),
                new CredentialManagerCallback<CreateCredentialResponse, CreateCredentialException>() {
                    @Override
                    public void onResult(CreateCredentialResponse result) {
                        if (!(result instanceof CreatePublicKeyCredentialResponse)) {
                            callback.onFailed(new IllegalStateException("The system returned an unexpected credential"));
                            return;
                        }
                        try {
                            callback.onSuccess(new JSONObject(((CreatePublicKeyCredentialResponse) result).getRegistrationResponseJson()));
                        } catch (JSONException e) {
                            callback.onFailed(e);
                        }
                    }

                    @Override
                    public void onError(@NonNull CreateCredentialException e) {
                        callback.onFailed(e instanceof CreateCredentialCancellationException ? new PasskeyCancelledException(e) : e);
                    }
                });
    }
}
