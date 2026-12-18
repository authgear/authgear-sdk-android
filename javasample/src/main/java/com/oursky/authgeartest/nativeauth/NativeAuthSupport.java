package com.oursky.authgeartest.nativeauth;

import androidx.annotation.NonNull;

import com.oursky.authgear.CancelException;
import com.oursky.authgear.OAuthException;
import com.oursky.authgear.OnAuthenticateListener;
import com.oursky.authgear.OnReauthenticateListener;
import com.oursky.authgear.ServerException;
import com.oursky.authgear.UserInfo;
import com.oursky.authgear.authflow.AuthflowActionType;
import com.oursky.authgear.authflow.AuthflowState;
import com.oursky.authgear.authflow.OnAuthflowStateListener;

import java.util.HashMap;
import java.util.Map;

import com.oursky.authgear.authflow.AuthflowInput;

final class NativeAuthSupport {
    private NativeAuthSupport() {
    }

    /** Builds the input of a step from alternating keys and values, such as `input("code", "123456")`. */
    static AuthflowInput input(Object... keysAndValues) {
        Map<String, Object> fields = new HashMap<>();
        for (int i = 0; i < keysAndValues.length; i += 2) {
            fields.put((String) keysAndValues[i], keysAndValues[i + 1]);
        }
        return new AuthflowInput(fields);
    }

    /**
     * Checks that the server returned the step the flow shows next. `config` is the file whose comment has the flow's
     * config.
     */
    static void expectStep(AuthflowState state, AuthflowActionType type, String config) throws NativeAuthUnexpectedStepException {
        if (state.getAction().getType() != type) {
            throw new NativeAuthUnexpectedStepException(
                    "Expected the step " + type + ", but the server returned " + state.getAction().getType()
                            + ". Check that authgear.yaml has the config in " + config + ".");
        }
    }

    static NativeAuthUnexpectedStepException expectedFinish(String config) {
        return new NativeAuthUnexpectedStepException(
                "Expected the flow to finish. Check that authgear.yaml has the config in " + config + ".");
    }

    /** The error as the user reads it: the reason of the server, or the message. */
    static String describe(Throwable throwable) {
        if (throwable instanceof ServerException) {
            ServerException e = (ServerException) throwable;
            return e.getReason() + ": " + e.getMessage();
        }
        if (throwable instanceof OAuthException) {
            OAuthException e = (OAuthException) throwable;
            return e.getError() + ": " + (e.getErrorDescription() == null ? "" : e.getErrorDescription());
        }
        return throwable.getMessage() == null ? throwable.toString() : throwable.getMessage();
    }

    /** A cancel is not an error to show. */
    static boolean isCancel(Throwable throwable) {
        return throwable instanceof CancelException || throwable instanceof NativeAuthPasskey.PasskeyCancelledException;
    }

    /**
     * The listener of a call that returns a state. It stops the progress indicator, then runs `handler`, which may start
     * the next call. A failure of the call, or what `handler` throws, is shown as the error of the step.
     */
    static OnAuthflowStateListener stateListener(NativeAuthScreen screen, NativeAuthStateHandler handler) {
        return new OnAuthflowStateListener() {
            @Override
            public void onSuccess(@NonNull AuthflowState state) {
                screen.setLoading(false);
                try {
                    handler.handle(state);
                } catch (Exception e) {
                    screen.showError(e);
                }
            }

            @Override
            public void onFailed(@NonNull Throwable throwable) {
                screen.setLoading(false);
                screen.showError(throwable);
            }
        };
    }

    /** The listener of a finish method that signs the user in. */
    static OnAuthenticateListener finishListener(NativeAuthScreen screen) {
        return new OnAuthenticateListener() {
            @Override
            public void onAuthenticated(@NonNull UserInfo userInfo) {
                screen.setLoading(false);
                screen.finishWithUserInfo(userInfo);
            }

            @Override
            public void onAuthenticationFailed(@NonNull Throwable throwable) {
                screen.setLoading(false);
                screen.showError(throwable);
            }
        };
    }

    /** The listener of the finish method of a reauthentication. */
    static OnReauthenticateListener reauthListener(NativeAuthScreen screen, Runnable onFinished) {
        return new OnReauthenticateListener() {
            @Override
            public void onFinished(@NonNull UserInfo userInfo) {
                screen.setLoading(false);
                onFinished.run();
            }

            @Override
            public void onFailed(@NonNull Throwable throwable) {
                screen.setLoading(false);
                screen.showError(throwable);
            }
        };
    }
}
