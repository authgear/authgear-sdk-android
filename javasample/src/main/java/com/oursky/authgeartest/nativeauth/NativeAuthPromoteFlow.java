package com.oursky.authgeartest.nativeauth;

import com.oursky.authgear.authflow.AuthflowActionType;
import com.oursky.authgear.authflow.AuthflowFinishedState;
import com.oursky.authgear.authflow.AuthflowInput;
import com.oursky.authgear.authflow.AuthflowState;

// Promote the anonymous user of this device to an email + password user.
// Paste this item under `authentication_flow:` in authgear.yaml, with the
// project config in NativeAuthActivity.java:
//
// promote_flows:
// - name: demo_promote_email_password
//   steps:
//   - name: identify
//     type: identify
//     one_of:
//     - identification: email
//       steps:
//       - type: verify
//         target_step: identify
//       - type: create_authenticator
//         one_of:
//         - authentication: primary_password
final class NativeAuthPromoteFlow implements NativeAuthFlow {
    private static final String FLOW_NAME = "demo_promote_email_password";
    private static final String CONFIG = "NativeAuthPromoteFlow.java";

    private NativeAuthScreen screen;
    private AuthflowState state;

    @Override
    public void start(NativeAuthScreen screen) {
        this.screen = screen;
        screen.setLoading(true);
        // Fails with AnonymousUserNotFoundException when this device has no anonymous user.
        screen.authflow().promote(NativeAuthSupport.stateListener(screen, first -> {
            NativeAuthSupport.expectStep(first, AuthflowActionType.IDENTIFY, CONFIG);
            state = first;
            showEmail();
        }), screen.handler(), FLOW_NAME);
    }

    private void showEmail() {
        screen.showForm("Enter an email to keep your account.", new NativeAuthField[]{NativeAuthField.email()}, "Continue",
                values -> submit(NativeAuthSupport.input("identification", "email", "login_id", values[0]),
                        AuthflowActionType.VERIFY, this::showVerifyEmail));
    }

    private void showVerifyEmail() {
        screen.showForm("Enter the code sent to your email.", new NativeAuthField[]{NativeAuthField.code()}, "Verify",
                values -> submit(NativeAuthSupport.input("code", values[0]),
                        AuthflowActionType.CREATE_AUTHENTICATOR, this::showNewPassword),
                new NativeAuthButton("Resend", this::resend));
    }

    private void showNewPassword() {
        screen.showForm("Set a password.", new NativeAuthField[]{NativeAuthField.newPassword()}, "Save",
                values -> submitPassword(values[0]));
    }

    private void submit(AuthflowInput input, AuthflowActionType expected, Runnable showNext) {
        screen.setLoading(true);
        state.input(input, NativeAuthSupport.stateListener(screen, next -> {
            NativeAuthSupport.expectStep(next, expected, CONFIG);
            state = next;
            showNext.run();
        }), screen.handler());
    }

    private void submitPassword(String password) {
        screen.setLoading(true);
        state.input(NativeAuthSupport.input("authentication", "primary_password", "new_password", password), NativeAuthSupport.stateListener(screen, next -> {
            if (!(next instanceof AuthflowFinishedState)) {
                throw NativeAuthSupport.expectedFinish(CONFIG);
            }
            screen.setLoading(true);
            screen.authflow().finishPromote((AuthflowFinishedState) next, NativeAuthSupport.finishListener(screen), screen.handler());
        }), screen.handler());
    }

    private void resend() {
        screen.setLoading(true);
        state.input(NativeAuthSupport.input("resend", true), NativeAuthSupport.stateListener(screen, next -> state = next), screen.handler());
    }
}
