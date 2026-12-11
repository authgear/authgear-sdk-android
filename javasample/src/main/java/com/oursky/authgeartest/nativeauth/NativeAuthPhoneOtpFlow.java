package com.oursky.authgeartest.nativeauth;

import com.oursky.authgear.authflow.Authflow;
import com.oursky.authgear.authflow.AuthflowActionType;
import com.oursky.authgear.authflow.AuthflowAuthentication;
import com.oursky.authgear.authflow.AuthflowAuthenticationData;
import com.oursky.authgear.authflow.AuthflowAuthenticationOption;
import com.oursky.authgear.authflow.AuthflowFinishedState;
import com.oursky.authgear.authflow.AuthflowState;
import com.oursky.authgear.authflow.OnAuthflowStateListener;

// Phone number with a one-time password by SMS, and no password.
// Paste these items under `authentication_flow:` in authgear.yaml, with the
// project config in NativeAuthActivity.java:
//
// signup_flows:
// - name: demo_phone_otp
//   steps:
//   - name: identify
//     type: identify
//     one_of:
//     - identification: phone
//       steps:
//       - type: verify
//         target_step: identify
//       # The phone was just verified, so this sends no second code.
//       - type: create_authenticator
//         one_of:
//         - authentication: primary_oob_otp_sms
//           target_step: identify
// login_flows:
// - name: demo_phone_otp
//   steps:
//   - name: identify
//     type: identify
//     one_of:
//     - identification: phone
//   - type: authenticate
//     one_of:
//     - authentication: primary_oob_otp_sms
//       target_step: identify
//   - type: check_account_status
final class NativeAuthPhoneOtpFlow implements NativeAuthFlow {
    enum Mode {
        LOGIN,
        SIGNUP
    }

    private static final String FLOW_NAME = "demo_phone_otp";
    private static final String CONFIG = "NativeAuthPhoneOtpFlow.java";

    private final Mode mode;
    private NativeAuthScreen screen;
    private AuthflowState state;

    NativeAuthPhoneOtpFlow(Mode mode) {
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
            showPhone();
        });
        if (mode == Mode.LOGIN) {
            authflow.login(listener, screen.handler(), FLOW_NAME);
        } else {
            authflow.signup(listener, screen.handler(), FLOW_NAME);
        }
    }

    private void showPhone() {
        screen.showForm("Enter your phone number.", new NativeAuthField[]{NativeAuthField.phone()}, "Send code",
                values -> submitPhone(values[0]));
    }

    private void showCode() {
        screen.showForm("Enter the code sent to your phone.", new NativeAuthField[]{NativeAuthField.code()}, "Verify",
                values -> submitCode(values[0]),
                new NativeAuthButton("Resend", this::resend));
    }

    private void submitPhone(String phone) {
        screen.setLoading(true);
        state.input(NativeAuthSupport.input("identification", "phone", "login_id", phone), NativeAuthSupport.stateListener(screen, next -> {
            if (mode == Mode.SIGNUP) {
                // Verifying the phone sends the code.
                NativeAuthSupport.expectStep(next, AuthflowActionType.VERIFY, CONFIG);
                state = next;
                showCode();
                return;
            }
            // Choosing the SMS option sends the code.
            NativeAuthSupport.expectStep(next, AuthflowActionType.AUTHENTICATE, CONFIG);
            int index = -1;
            if (next.getAction().getData() instanceof AuthflowAuthenticationData) {
                AuthflowAuthenticationData data = (AuthflowAuthenticationData) next.getAction().getData();
                for (int i = 0; i < data.getOptions().size(); i++) {
                    AuthflowAuthenticationOption option = data.getOptions().get(i);
                    if (option.getAuthentication() == AuthflowAuthentication.PRIMARY_OOB_OTP_SMS) {
                        index = i;
                        break;
                    }
                }
            }
            if (index < 0) {
                throw new NativeAuthUnexpectedStepException("No SMS option. Check that authgear.yaml has the config in " + CONFIG + ".");
            }
            screen.setLoading(true);
            next.input(NativeAuthSupport.input("authentication", "primary_oob_otp_sms", "index", index),
                    NativeAuthSupport.stateListener(screen, codeSent -> {
                        NativeAuthSupport.expectStep(codeSent, AuthflowActionType.AUTHENTICATE, CONFIG);
                        state = codeSent;
                        showCode();
                    }), screen.handler());
        }), screen.handler());
    }

    private void submitCode(String code) {
        screen.setLoading(true);
        state.input(NativeAuthSupport.input("code", code), NativeAuthSupport.stateListener(screen, next -> {
            if (mode == Mode.SIGNUP && !(next instanceof AuthflowFinishedState)) {
                // The phone is verified; create the SMS authenticator for it.
                NativeAuthSupport.expectStep(next, AuthflowActionType.CREATE_AUTHENTICATOR, CONFIG);
                screen.setLoading(true);
                next.input(NativeAuthSupport.input("authentication", "primary_oob_otp_sms"),
                        NativeAuthSupport.stateListener(screen, this::finish), screen.handler());
                return;
            }
            finish(next);
        }), screen.handler());
    }

    private void finish(AuthflowState next) throws Exception {
        if (!(next instanceof AuthflowFinishedState)) {
            throw NativeAuthSupport.expectedFinish(CONFIG);
        }
        AuthflowFinishedState finished = (AuthflowFinishedState) next;
        screen.setLoading(true);
        if (mode == Mode.LOGIN) {
            screen.authflow().finishLogin(finished, NativeAuthSupport.finishListener(screen), screen.handler());
        } else {
            screen.authflow().finishSignup(finished, NativeAuthSupport.finishListener(screen), screen.handler());
        }
    }

    private void resend() {
        screen.setLoading(true);
        state.input(NativeAuthSupport.input("resend", true), NativeAuthSupport.stateListener(screen, next -> state = next), screen.handler());
    }
}
