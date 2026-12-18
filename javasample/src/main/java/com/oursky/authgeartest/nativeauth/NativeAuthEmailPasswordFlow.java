package com.oursky.authgeartest.nativeauth;

import com.oursky.authgear.authflow.Authflow;
import com.oursky.authgear.authflow.AuthflowActionType;
import com.oursky.authgear.authflow.AuthflowAuthentication;
import com.oursky.authgear.authflow.AuthflowAuthenticationData;
import com.oursky.authgear.authflow.AuthflowAuthenticationOption;
import com.oursky.authgear.authflow.AuthflowCreatePasskeyData;
import com.oursky.authgear.authflow.AuthflowFinishedState;
import com.oursky.authgear.authflow.AuthflowInput;
import com.oursky.authgear.authflow.AuthflowState;
import com.oursky.authgear.authflow.AuthflowType;
import com.oursky.authgear.authflow.OnAuthflowStateListener;

import org.json.JSONObject;

// Email + password, with SMS as the second factor.
// Paste these items under `authentication_flow:` in authgear.yaml, with the
// project config in NativeAuthActivity.java:
//
// signup_flows:
// - name: demo_email_password_sms_2fa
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
//       - type: create_authenticator
//         one_of:
//         - authentication: secondary_oob_otp_sms
//   # Offers to create a passkey, which the user can skip. It needs the passkey config in
//   # NativeAuthPasskey.java.
//   - type: prompt_create_passkey
// login_flows:
// - name: demo_email_password_sms_2fa
//   steps:
//   - type: identify
//     one_of:
//     - identification: email
//   - type: authenticate
//     one_of:
//     - authentication: primary_password
//       steps:
//       # Optional, so a user without SMS 2FA, such as a promoted user, can log in.
//       - type: authenticate
//         optional: true
//         one_of:
//         - authentication: secondary_oob_otp_sms
//     # Offered next to the password, for a user who has a passkey. It finishes the login
//     # alone, because the second factor is a step of the password only.
//     - authentication: primary_passkey
//   - type: check_account_status
// signup_login_flows:
// - name: demo_email_password_sms_2fa
//   steps:
//   - type: identify
//     one_of:
//     - identification: email
//       signup_flow: demo_email_password_sms_2fa
//       login_flow: demo_email_password_sms_2fa
final class NativeAuthEmailPasswordFlow implements NativeAuthFlow {
    enum Mode {
        LOGIN,
        SIGNUP,
        SIGNUP_LOGIN
    }

    private static final String FLOW_NAME = "demo_email_password_sms_2fa";
    private static final String CONFIG = "NativeAuthEmailPasswordFlow.java";

    private enum Step {
        EMAIL,
        // Signup
        VERIFY_EMAIL,
        NEW_PASSWORD,
        PHONE_FOR_2FA,
        VERIFY_PHONE_FOR_2FA,
        CREATE_PASSKEY,
        // Login
        PASSWORD,
        SMS_CODE
    }

    private final Mode mode;
    private NativeAuthScreen screen;
    private Step step;
    private AuthflowState state;
    // The WebAuthn options of the passkey the login step offers, and of the one the signup step creates.
    private JSONObject passkeyRequestOptions;
    private JSONObject passkeyCreationOptions;

    NativeAuthEmailPasswordFlow(Mode mode) {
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
            show(Step.EMAIL);
        });
        switch (mode) {
            case LOGIN:
                authflow.login(listener, screen.handler(), FLOW_NAME);
                break;
            case SIGNUP:
                authflow.signup(listener, screen.handler(), FLOW_NAME);
                break;
            default:
                authflow.signupLogin(listener, screen.handler(), FLOW_NAME);
                break;
        }
    }

    private void show(Step next) {
        step = next;
        switch (next) {
            case EMAIL:
                screen.showForm("Enter your email.", new NativeAuthField[]{NativeAuthField.email()}, "Continue",
                        values -> submit(NativeAuthSupport.input("identification", "email", "login_id", values[0])));
                break;
            case VERIFY_EMAIL:
                showCode("Enter the code sent to your email.");
                break;
            case NEW_PASSWORD:
                screen.showForm("Set a password.", new NativeAuthField[]{NativeAuthField.newPassword()}, "Continue",
                        values -> submit(NativeAuthSupport.input("authentication", "primary_password", "new_password", values[0])));
                break;
            case PHONE_FOR_2FA:
                screen.showForm("Enter the phone number that receives your two-factor codes.", new NativeAuthField[]{NativeAuthField.phone()}, "Send code",
                        values -> submit(NativeAuthSupport.input("authentication", "secondary_oob_otp_sms", "target", values[0])));
                break;
            case VERIFY_PHONE_FOR_2FA:
            case SMS_CODE:
                showCode("Enter the code sent to your phone.");
                break;
            case CREATE_PASSKEY:
                screen.showForm("Create a passkey to log in without a password next time.", new NativeAuthField[]{}, "Create a passkey",
                        values -> createPasskey(), new NativeAuthButton("Skip", this::skipPasskey));
                break;
            case PASSWORD:
                NativeAuthSubmit logIn = values -> submit(NativeAuthSupport.input("authentication", "primary_password", "password", values[0]));
                if (passkeyRequestOptions == null) {
                    screen.showForm("Enter your password.", new NativeAuthField[]{NativeAuthField.password()}, "Log in", logIn);
                } else {
                    screen.showForm("Enter your password.", new NativeAuthField[]{NativeAuthField.password()}, "Log in", logIn,
                            new NativeAuthButton("Use a passkey", this::signInWithPasskey));
                }
                break;
        }
    }

    private void signInWithPasskey() {
        screen.setLoading(true);
        NativeAuthPasskey.get(screen.activity(), passkeyRequestOptions, new NativeAuthPasskey.Callback() {
            @Override
            public void onSuccess(JSONObject credential) {
                submit(NativeAuthSupport.input("authentication", "primary_passkey", "assertion_response", credential));
            }

            @Override
            public void onFailed(Throwable throwable) {
                screen.setLoading(false);
                if (!NativeAuthSupport.isCancel(throwable)) {
                    screen.showError(throwable);
                }
            }
        });
    }

    private void createPasskey() {
        screen.setLoading(true);
        NativeAuthPasskey.create(screen.activity(), passkeyCreationOptions, new NativeAuthPasskey.Callback() {
            @Override
            public void onSuccess(JSONObject credential) {
                submit(NativeAuthSupport.input("creation_response", credential));
            }

            @Override
            public void onFailed(Throwable throwable) {
                screen.setLoading(false);
                if (!NativeAuthSupport.isCancel(throwable)) {
                    screen.showError(throwable);
                }
            }
        });
    }

    private void skipPasskey() {
        submit(NativeAuthSupport.input("skip", true));
    }

    private void showCode(String message) {
        screen.showForm(message, new NativeAuthField[]{NativeAuthField.code()}, "Verify",
                values -> submit(NativeAuthSupport.input("code", values[0])),
                new NativeAuthButton("Resend", this::resend));
    }

    private void submit(AuthflowInput input) {
        screen.setLoading(true);
        state.input(input, NativeAuthSupport.stateListener(screen, this::advance), screen.handler());
    }

    private void resend() {
        screen.setLoading(true);
        state.input(NativeAuthSupport.input("resend", true), NativeAuthSupport.stateListener(screen, next -> state = next), screen.handler());
    }

    /** Shows the screen for the state the server returned. The order is the one of the config above. */
    private void advance(AuthflowState next) throws Exception {
        if (next instanceof AuthflowFinishedState) {
            finish((AuthflowFinishedState) next);
            return;
        }
        switch (step) {
            case EMAIL:
                // A signupLogin flow becomes a login or a signup flow once the email is entered.
                if (next.getType() == AuthflowType.LOGIN) {
                    NativeAuthSupport.expectStep(next, AuthflowActionType.AUTHENTICATE, CONFIG);
                    passkeyRequestOptions = passkeyRequestOptionsOf(next);
                    state = next;
                    show(Step.PASSWORD);
                } else {
                    NativeAuthSupport.expectStep(next, AuthflowActionType.VERIFY, CONFIG);
                    state = next;
                    show(Step.VERIFY_EMAIL);
                }
                return;
            case VERIFY_EMAIL:
                NativeAuthSupport.expectStep(next, AuthflowActionType.CREATE_AUTHENTICATOR, CONFIG);
                state = next;
                show(Step.NEW_PASSWORD);
                return;
            case NEW_PASSWORD:
                NativeAuthSupport.expectStep(next, AuthflowActionType.CREATE_AUTHENTICATOR, CONFIG);
                state = next;
                show(Step.PHONE_FOR_2FA);
                return;
            case PHONE_FOR_2FA:
                NativeAuthSupport.expectStep(next, AuthflowActionType.CREATE_AUTHENTICATOR, CONFIG);
                state = next;
                show(Step.VERIFY_PHONE_FOR_2FA);
                return;
            case VERIFY_PHONE_FOR_2FA:
                // The last step of the signup flow offers a passkey, when the config has it.
                NativeAuthSupport.expectStep(next, AuthflowActionType.PROMPT_CREATE_PASSKEY, CONFIG);
                if (!(next.getAction().getData() instanceof AuthflowCreatePasskeyData)
                        || ((AuthflowCreatePasskeyData) next.getAction().getData()).getCreationOptions() == null) {
                    throw NativeAuthSupport.expectedFinish(CONFIG);
                }
                passkeyCreationOptions = ((AuthflowCreatePasskeyData) next.getAction().getData()).getCreationOptions();
                state = next;
                show(Step.CREATE_PASSKEY);
                return;
            case PASSWORD:
                chooseSmsSecondFactor(next);
                return;
            default:
                throw NativeAuthSupport.expectedFinish(CONFIG);
        }
    }

    /** The request options of the passkey that the step offers, or null when it offers none. */
    private static JSONObject passkeyRequestOptionsOf(AuthflowState authenticate) {
        if (authenticate.getAction().getData() instanceof AuthflowAuthenticationData) {
            AuthflowAuthenticationData data = (AuthflowAuthenticationData) authenticate.getAction().getData();
            for (AuthflowAuthenticationOption option : data.getOptions()) {
                if (option.getAuthentication() == AuthflowAuthentication.PRIMARY_PASSKEY) {
                    return option.getRequestOptions();
                }
            }
        }
        return null;
    }

    /** The second factor: pick the SMS option, which sends the code. */
    private void chooseSmsSecondFactor(AuthflowState next) throws Exception {
        NativeAuthSupport.expectStep(next, AuthflowActionType.AUTHENTICATE, CONFIG);
        int index = -1;
        if (next.getAction().getData() instanceof AuthflowAuthenticationData) {
            AuthflowAuthenticationData data = (AuthflowAuthenticationData) next.getAction().getData();
            for (int i = 0; i < data.getOptions().size(); i++) {
                AuthflowAuthenticationOption option = data.getOptions().get(i);
                if (option.getAuthentication() == AuthflowAuthentication.SECONDARY_OOB_OTP_SMS) {
                    index = i;
                    break;
                }
            }
        }
        if (index < 0) {
            throw new NativeAuthUnexpectedStepException("The user has no SMS second factor. Check that authgear.yaml has the config in " + CONFIG + ".");
        }
        screen.setLoading(true);
        next.input(NativeAuthSupport.input("authentication", "secondary_oob_otp_sms", "index", index),
                NativeAuthSupport.stateListener(screen, codeSent -> {
                    NativeAuthSupport.expectStep(codeSent, AuthflowActionType.AUTHENTICATE, CONFIG);
                    state = codeSent;
                    show(Step.SMS_CODE);
                }), screen.handler());
    }

    private void finish(AuthflowFinishedState finished) {
        screen.setLoading(true);
        Authflow authflow = screen.authflow();
        switch (mode) {
            case LOGIN:
                authflow.finishLogin(finished, NativeAuthSupport.finishListener(screen), screen.handler());
                break;
            case SIGNUP:
                authflow.finishSignup(finished, NativeAuthSupport.finishListener(screen), screen.handler());
                break;
            default:
                authflow.finishSignupLogin(finished, NativeAuthSupport.finishListener(screen), screen.handler());
                break;
        }
    }
}
