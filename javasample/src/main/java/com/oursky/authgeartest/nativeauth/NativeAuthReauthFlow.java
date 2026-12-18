package com.oursky.authgeartest.nativeauth;

import androidx.annotation.NonNull;

import com.oursky.authgear.OnRefreshIDTokenListener;
import com.oursky.authgear.authflow.AuthflowActionType;
import com.oursky.authgear.authflow.AuthflowFinishedState;
import com.oursky.authgear.authflow.AuthflowState;

// Authenticate the signed-in user again with their password.
// Paste this item under `authentication_flow:` in authgear.yaml, with the
// project config in NativeAuthActivity.java:
//
// reauth_flows:
// - name: demo_reauth_password
//   steps:
//   # The server identifies the user from the ID token, so the app never sees this step.
//   - type: identify
//     one_of:
//     - identification: id_token
//   - type: authenticate
//     one_of:
//     - authentication: primary_password
final class NativeAuthReauthFlow implements NativeAuthFlow {
    private static final String FLOW_NAME = "demo_reauth_password";
    private static final String CONFIG = "NativeAuthReauthFlow.java";

    private NativeAuthScreen screen;
    private AuthflowState state;

    @Override
    public void start(NativeAuthScreen screen) {
        this.screen = screen;
        screen.setLoading(true);
        // As the browser reauthentication: refresh the ID token first. reauth() fails without one.
        screen.authgear().refreshIDToken(new OnRefreshIDTokenListener() {
            @Override
            public void onFinished() {
                screen.authflow().reauth(NativeAuthSupport.stateListener(screen, first -> {
                    NativeAuthSupport.expectStep(first, AuthflowActionType.AUTHENTICATE, CONFIG);
                    state = first;
                    showPassword();
                }), screen.handler(), FLOW_NAME);
            }

            @Override
            public void onFailed(@NonNull Throwable throwable) {
                screen.setLoading(false);
                screen.showError(throwable);
            }
        }, screen.handler());
    }

    private void showPassword() {
        screen.showForm("Enter your password to continue.", new NativeAuthField[]{NativeAuthField.password()}, "Continue",
                values -> submitPassword(values[0]));
    }

    private void submitPassword(String password) {
        screen.setLoading(true);
        state.input(NativeAuthSupport.input("authentication", "primary_password", "password", password), NativeAuthSupport.stateListener(screen, next -> {
            if (!(next instanceof AuthflowFinishedState)) {
                throw NativeAuthSupport.expectedFinish(CONFIG);
            }
            screen.setLoading(true);
            screen.authflow().finishReauth((AuthflowFinishedState) next, NativeAuthSupport.reauthListener(screen, () -> {
                Object authTime = screen.authgear().getAuthTime();
                screen.finishWithMessage("Reauthenticated. auth_time: " + (authTime == null ? "unknown" : authTime));
            }), screen.handler());
        }), screen.handler());
    }
}
