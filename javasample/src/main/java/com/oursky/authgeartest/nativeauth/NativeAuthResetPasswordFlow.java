package com.oursky.authgeartest.nativeauth;

import android.net.Uri;

import com.oursky.authgear.authflow.Authflow;
import com.oursky.authgear.authflow.AuthflowActionType;
import com.oursky.authgear.authflow.AuthflowState;
import com.oursky.authgear.authflow.OnAuthflowStateListener;

// Forgot password: reset it with a link or a code sent by email.
// Paste these items under `authentication_flow:` in authgear.yaml, with the
// project config in NativeAuthActivity.java:
//
// account_recovery_flows:
// - name: demo_reset_password_link
//   steps:
//   - type: identify
//     one_of:
//     - identification: email
//       on_failure: ignore
//       steps:
//       - type: select_destination
//         allowed_channels:
//         - channel: email
//           otp_form: link
//   - type: verify_account_recovery_code
//   - type: reset_password
// - name: demo_reset_password_code
//   steps:
//   - type: identify
//     one_of:
//     - identification: email
//       on_failure: ignore
//       steps:
//       - type: select_destination
//         allowed_channels:
//         - channel: email
//           otp_form: code
//   - type: verify_account_recovery_code
//   - type: reset_password
//
// The link opens Auth UI's reset page by default, so this example asks the user to
// paste it. To open the app instead, set `ui.custom_ui_endpoints.account_recovery`
// to an App Link of the app (this needs the `custom_ui_enabled` feature), add an
// intent filter for it, and pass the data of the intent the app receives to
// `authflow.accountRecoveryWithLink(...)`.
final class NativeAuthResetPasswordFlow implements NativeAuthFlow {
    enum Mode {
        LINK,
        CODE
    }

    private static final String CONFIG = "NativeAuthResetPasswordFlow.java";

    private final Mode mode;
    private NativeAuthScreen screen;
    private AuthflowState state;

    NativeAuthResetPasswordFlow(Mode mode) {
        this.mode = mode;
    }

    @Override
    public void start(NativeAuthScreen screen) {
        this.screen = screen;
        screen.setLoading(true);
        Authflow authflow = screen.authflow();
        OnAuthflowStateListener listener = NativeAuthSupport.stateListener(screen, first -> {
            NativeAuthSupport.expectStep(first, AuthflowActionType.IDENTIFY, CONFIG);
            state = first;
            showEmail();
        });
        authflow.accountRecovery(listener, screen.handler(), mode == Mode.LINK ? "demo_reset_password_link" : "demo_reset_password_code");
    }

    private void showEmail() {
        screen.showForm("Enter the email of your account.", new NativeAuthField[]{NativeAuthField.email()}, "Continue",
                values -> submitEmail(values[0]));
    }

    private void showSecret() {
        NativeAuthButton resend = new NativeAuthButton("Resend", this::resend);
        if (mode == Mode.LINK) {
            screen.showForm("If the account exists, an email with a link was sent. Copy the link from the email, and paste it here.",
                    new NativeAuthField[]{NativeAuthField.link()}, "Continue", values -> submitLink(values[0]), resend);
        } else {
            screen.showForm("If the account exists, an email with a code was sent.",
                    new NativeAuthField[]{NativeAuthField.code()}, "Continue", values -> submitCode(values[0]), resend);
        }
    }

    private void showNewPassword() {
        screen.showForm("Set a new password.", new NativeAuthField[]{NativeAuthField.newPassword()}, "Reset password",
                values -> submitNewPassword(values[0]));
    }

    private void submitEmail(String email) {
        screen.setLoading(true);
        state.input(NativeAuthSupport.input("identification", "email", "login_id", email), NativeAuthSupport.stateListener(screen, destinations -> {
            NativeAuthSupport.expectStep(destinations, AuthflowActionType.SELECT_DESTINATION, CONFIG);
            // The config allows one destination.
            screen.setLoading(true);
            destinations.input(NativeAuthSupport.input("index", 0), NativeAuthSupport.stateListener(screen, sent -> {
                NativeAuthSupport.expectStep(sent, AuthflowActionType.VERIFY_ACCOUNT_RECOVERY_CODE, CONFIG);
                state = sent;
                showSecret();
            }), screen.handler());
        }), screen.handler());
    }

    private void submitLink(String text) {
        Uri link = Uri.parse(text.trim());
        screen.setLoading(true);
        // The link finds the flow, so this works even after the app was relaunched.
        screen.authflow().accountRecoveryWithLink(link, NativeAuthSupport.stateListener(screen, next -> {
            NativeAuthSupport.expectStep(next, AuthflowActionType.RESET_PASSWORD, CONFIG);
            state = next;
            showNewPassword();
        }), screen.handler());
    }

    private void submitCode(String code) {
        screen.setLoading(true);
        state.input(NativeAuthSupport.input("account_recovery_code", code), NativeAuthSupport.stateListener(screen, next -> {
            NativeAuthSupport.expectStep(next, AuthflowActionType.RESET_PASSWORD, CONFIG);
            state = next;
            showNewPassword();
        }), screen.handler());
    }

    private void submitNewPassword(String password) {
        screen.setLoading(true);
        state.input(NativeAuthSupport.input("new_password", password), NativeAuthSupport.stateListener(screen, next -> {
            // Account recovery issues no token, so there is no finish method.
            if (!next.isFinished()) {
                throw NativeAuthSupport.expectedFinish(CONFIG);
            }
            screen.finishWithMessage("Your password is reset. Log in with the new password.");
        }), screen.handler());
    }

    private void resend() {
        screen.setLoading(true);
        state.input(NativeAuthSupport.input("resend", true), NativeAuthSupport.stateListener(screen, next -> state = next), screen.handler());
    }
}
