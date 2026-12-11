package com.oursky.authgeartest.nativeauth;

import android.app.Activity;
import android.os.Handler;

import com.oursky.authgear.Authgear;
import com.oursky.authgear.UserInfo;
import com.oursky.authgear.authflow.Authflow;

/** What a flow can do on the screen that hosts it. All of it is called on the main thread. */
interface NativeAuthScreen {
    /** The activity that hosts the flow, which the system passkey sheet is shown on. */
    Activity activity();

    Authgear authgear();

    Authflow authflow();

    /** The handler of the main thread, on which the listeners of the SDK are called. */
    Handler handler();

    /** Shows a progress indicator and disables the form while a call runs. */
    void setLoading(boolean loading);

    /**
     * Shows one form: a message, a field for each of `fields`, a button that is enabled once every field has text, and
     * `extraButtons`. It replaces the form on the screen.
     */
    void showForm(String message, NativeAuthField[] fields, String buttonTitle, NativeAuthSubmit onSubmit, NativeAuthButton... extraButtons);

    /** Shows the error in an alert. The form stays, so the user can try again. */
    void showError(Throwable throwable);

    /** The flow signed the user in: gives the user to the main screen and closes this one. */
    void finishWithUserInfo(UserInfo userInfo);

    /** The flow is complete and signed nobody in: shows the message, then closes this screen. */
    void finishWithMessage(String message);
}
