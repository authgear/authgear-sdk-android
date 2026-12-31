package com.oursky.authgeartest.nativeauth;

import android.net.Uri;

import androidx.annotation.NonNull;

import com.oursky.authgear.CancelException;
import com.oursky.authgear.authflow.Authflow;
import com.oursky.authgear.authflow.AuthflowActionType;
import com.oursky.authgear.authflow.AuthflowAuthentication;
import com.oursky.authgear.authflow.AuthflowAuthenticationData;
import com.oursky.authgear.authflow.AuthflowAuthenticationOption;
import com.oursky.authgear.authflow.AuthflowCancellable;
import com.oursky.authgear.authflow.AuthflowFinishedState;
import com.oursky.authgear.authflow.AuthflowLoginLinkState;
import com.oursky.authgear.authflow.AuthflowState;
import com.oursky.authgear.authflow.OnAuthflowStateListener;
import com.oursky.authgear.authflow.OnLoginLinkListener;

// Log in with a link sent by email. Any user with an email login ID can use it: the server
// sets up the email authenticator the first time.
// Paste this item under `authentication_flow:` in authgear.yaml, with the
// project config in NativeAuthActivity.java, which turns email OTP into a login link:
//
// login_flows:
// - name: demo_email_link
//   steps:
//   - name: identify
//     type: identify
//     one_of:
//     - identification: email
//   - type: authenticate
//     one_of:
//     - authentication: primary_oob_otp_email
//       target_step: identify
//   - type: check_account_status
//
// The link opens Auth UI's approval page by default, on any device. To open the app instead,
// set `ui.custom_ui_endpoints.login_link` to an App Link of the app (this needs the
// `custom_ui_enabled` feature), add an intent filter for it, and pass the data of the intent
// the app receives to `authflow.approveLoginLink(...)`. This example approves a pasted link
// the same way.
final class NativeAuthEmailLinkFlow implements NativeAuthFlow {
    private static final String FLOW_NAME = "demo_email_link";
    private static final String CONFIG = "NativeAuthEmailLinkFlow.java";

    private NativeAuthScreen screen;
    private AuthflowState state;
    private AuthflowLoginLinkState linkState;
    /** The pending wait, or null when nothing waits. */
    private AuthflowCancellable waiting;
    /** Which wait is the current one, so a wait that was replaced by Resend leaves the screen alone. */
    private int waitId = 0;
    /** A response that arrives after the user left the screen starts no wait, and finishes nothing. */
    private boolean visible = true;

    @Override
    public void start(NativeAuthScreen screen) {
        this.screen = screen;
        screen.setLoading(true);
        screen.authflow().login(NativeAuthSupport.stateListener(screen, first -> {
            NativeAuthSupport.expectStep(first, AuthflowActionType.IDENTIFY, CONFIG);
            state = first;
            showEmail();
        }), screen.handler(), FLOW_NAME);
    }

    /** Stops waiting when the user leaves the screen. */
    @Override
    public void stop() {
        visible = false;
        stopWaiting();
    }

    private void showEmail() {
        screen.showForm("Enter your email.", new NativeAuthField[]{NativeAuthField.email()}, "Send link",
                values -> submitEmail(values[0]));
    }

    private void showWaiting() {
        String target = linkState == null || linkState.getData().getMaskedClaimValue() == null
                ? "your email" : linkState.getData().getMaskedClaimValue();
        String message = "Open the link sent to " + target + ", on this or another device."
                + (waiting != null ? "\n\nWaiting for the link to be opened..." : "")
                + "\n\nOr approve it in this app: copy the link from the email, and paste it here.";
        NativeAuthButton waitButton = waiting != null
                ? new NativeAuthButton("Stop waiting", this::stopWaitingAndShow)
                : new NativeAuthButton("Wait again", () -> startWaiting(linkState));
        screen.showForm(message, new NativeAuthField[]{NativeAuthField.link()}, "Approve",
                values -> approvePastedLink(values[0]),
                waitButton, new NativeAuthButton("Resend", this::resend));
    }

    private void submitEmail(String email) {
        screen.setLoading(true);
        state.input(NativeAuthSupport.input("identification", "email", "login_id", email), NativeAuthSupport.stateListener(screen, authenticate -> {
            NativeAuthSupport.expectStep(authenticate, AuthflowActionType.AUTHENTICATE, CONFIG);
            int index = -1;
            if (authenticate.getAction().getData() instanceof AuthflowAuthenticationData) {
                AuthflowAuthenticationData data = (AuthflowAuthenticationData) authenticate.getAction().getData();
                for (int i = 0; i < data.getOptions().size(); i++) {
                    AuthflowAuthenticationOption option = data.getOptions().get(i);
                    if (option.getAuthentication() == AuthflowAuthentication.PRIMARY_OOB_OTP_EMAIL) {
                        index = i;
                        break;
                    }
                }
            }
            if (index < 0) {
                throw new NativeAuthUnexpectedStepException(
                        "Expected the option primary_oob_otp_email. Check that authgear.yaml has the config in " + CONFIG + ".");
            }
            screen.setLoading(true);
            authenticate.input(NativeAuthSupport.input("authentication", "primary_oob_otp_email", "index", index),
                    NativeAuthSupport.stateListener(screen, this::waitFor), screen.handler());
        }), screen.handler());
    }

    private void waitFor(AuthflowState sent) throws Exception {
        if (!(sent instanceof AuthflowLoginLinkState)) {
            throw new NativeAuthUnexpectedStepException(
                    "Expected a login link. Check that authgear.yaml has email_otp_mode: login_link, as in NativeAuthActivity.java.");
        }
        startWaiting((AuthflowLoginLinkState) sent);
    }

    /** Waits with a handle of its own, so the screen stays usable to resend or approve a pasted link. */
    private void startWaiting(AuthflowLoginLinkState sent) {
        if (!visible) {
            return;
        }
        if (waiting != null) {
            waiting.cancel();
        }
        linkState = sent;
        waitId++;
        final int id = waitId;
        waiting = sent.waitForLoginLinkApproval(new OnAuthflowStateListener() {
            @Override
            public void onSuccess(@NonNull AuthflowState next) {
                // The wait ignores cancel once its check is sent, so it can succeed after stop().
                // Finishing then would sign the user in without telling the main screen.
                if (!visible) {
                    return;
                }
                // A replaced wait can still complete, when its link was approved just before Resend.
                // The flow has moved on, so this wait becomes the current one: finish it, and stop the other.
                if (id != waitId) {
                    if (waiting != null) {
                        waiting.cancel();
                    }
                    waitId = id;
                }
                waiting = null;
                if (!(next instanceof AuthflowFinishedState)) {
                    showWaiting();
                    screen.showError(NativeAuthSupport.expectedFinish(CONFIG));
                    return;
                }
                screen.setLoading(true);
                screen.authflow().finishLogin((AuthflowFinishedState) next, NativeAuthSupport.finishListener(screen), screen.handler());
            }

            @Override
            public void onFailed(@NonNull Throwable throwable) {
                // Stopped by the user, or replaced by the wait for a resent link; the one that cancelled updates the screen.
                if (throwable instanceof CancelException || id != waitId) {
                    return;
                }
                waiting = null;
                showWaiting();
                screen.showError(throwable);
            }
        }, screen.handler());
        showWaiting();
    }

    private void stopWaiting() {
        if (waiting != null) {
            waiting.cancel();
            waiting = null;
        }
    }

    private void stopWaitingAndShow() {
        stopWaiting();
        showWaiting();
    }

    private void resend() {
        screen.setLoading(true);
        linkState.input(NativeAuthSupport.input("resend", true), NativeAuthSupport.stateListener(screen, resent -> {
            if (!(resent instanceof AuthflowLoginLinkState)) {
                throw new NativeAuthUnexpectedStepException("Expected a login link after resending.");
            }
            startWaiting((AuthflowLoginLinkState) resent);
        }), screen.handler());
    }

    /** Inspects first, as an approval page does, so an invalid link fails before anything is approved. */
    private void approvePastedLink(String text) {
        Uri link = Uri.parse(text.trim());
        Authflow authflow = screen.authflow();
        screen.setLoading(true);
        authflow.inspectLoginLink(link, new OnLoginLinkListener() {
            @Override
            public void onSuccess() {
                authflow.approveLoginLink(link, new OnLoginLinkListener() {
                    @Override
                    public void onSuccess() {
                        // The pending wait continues on its own.
                        screen.setLoading(false);
                        showWaiting();
                    }

                    @Override
                    public void onFailed(@NonNull Throwable throwable) {
                        screen.setLoading(false);
                        screen.showError(throwable);
                    }
                }, screen.handler());
            }

            @Override
            public void onFailed(@NonNull Throwable throwable) {
                screen.setLoading(false);
                screen.showError(throwable);
            }
        }, screen.handler());
    }
}
