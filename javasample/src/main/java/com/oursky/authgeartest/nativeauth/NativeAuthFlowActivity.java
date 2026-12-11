package com.oursky.authgeartest.nativeauth;

import android.app.Activity;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.Toolbar;

import com.oursky.authgear.Authgear;
import com.oursky.authgear.UserInfo;
import com.oursky.authgear.authflow.Authflow;
import com.oursky.authgeartest.MainApplication;
import com.oursky.authgeartest.R;

/** Hosts one flow of NativeAuthFlowKind, and shows one form at a time. */
public class NativeAuthFlowActivity extends AppCompatActivity implements NativeAuthScreen {
    static final String EXTRA_FLOW = "flow";

    private final Handler handler = new Handler(Looper.getMainLooper());
    private LinearLayout form;
    private ProgressBar progress;
    private boolean loading = false;
    private Runnable refreshButton = () -> {
    };
    private NativeAuthFlow flow;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_native_auth_flow);
        Toolbar toolbar = findViewById(R.id.toolbar);
        setSupportActionBar(toolbar);
        form = findViewById(R.id.form);
        progress = findViewById(R.id.progress);

        // After the process died, Android restores this screen alone, and the container of the main screen is gone.
        if (MainApplication.getAuthgear() == null) {
            finish();
            return;
        }
        NativeAuthFlowKind kind = NativeAuthFlowKind.valueOf(getIntent().getStringExtra(EXTRA_FLOW));
        setTitle(kind.group + ": " + kind.title);
        // A rotation does not recreate this activity (see the manifest), so the flow lives as long as the screen.
        flow = kind.create();
        flow.start(this);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (flow != null) {
            flow.stop();
        }
    }

    @Override
    public Activity activity() {
        return this;
    }

    @Override
    public Authgear authgear() {
        return MainApplication.getAuthgear();
    }

    @Override
    public Authflow authflow() {
        return MainApplication.getAuthgear().getAuthflow();
    }

    @Override
    public Handler handler() {
        return handler;
    }

    @Override
    public void setLoading(boolean loading) {
        this.loading = loading;
        progress.setVisibility(loading ? View.VISIBLE : View.GONE);
        setEnabled(form, !loading);
        refreshButton.run();
    }

    private static void setEnabled(View view, boolean enabled) {
        view.setEnabled(enabled);
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                setEnabled(group.getChildAt(i), enabled);
            }
        }
    }

    @Override
    public void showForm(String message, NativeAuthField[] fields, String buttonTitle, NativeAuthSubmit onSubmit, NativeAuthButton... extraButtons) {
        form.removeAllViews();

        TextView messageView = new TextView(this);
        messageView.setText(message);
        messageView.setPadding(0, 0, 0, 16);
        form.addView(messageView);

        EditText[] inputs = new EditText[fields.length];
        for (int i = 0; i < fields.length; i++) {
            EditText input = new EditText(this);
            input.setHint(fields[i].hint);
            input.setInputType(fields[i].inputType);
            input.setSingleLine(true);
            inputs[i] = input;
            form.addView(input);
        }

        Button submit = new Button(this);
        submit.setText(buttonTitle);
        form.addView(submit);
        refreshButton = () -> {
            boolean filled = true;
            for (EditText input : inputs) {
                filled = filled && input.getText().length() > 0;
            }
            submit.setEnabled(!loading && filled);
        };
        TextWatcher watcher = new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                refreshButton.run();
            }
        };
        for (EditText input : inputs) {
            input.addTextChangedListener(watcher);
        }
        submit.setOnClickListener(view -> {
            String[] values = new String[inputs.length];
            for (int i = 0; i < inputs.length; i++) {
                values[i] = inputs[i].getText().toString();
            }
            onSubmit.onSubmit(values);
        });

        for (NativeAuthButton extra : extraButtons) {
            Button button = new Button(this);
            button.setText(extra.title);
            button.setOnClickListener(view -> extra.action.run());
            form.addView(button);
        }
        setLoading(loading);
    }

    @Override
    public void showError(Throwable throwable) {
        // A call that ends after the user left the screen has no window to show the error in.
        if (NativeAuthSupport.isCancel(throwable) || isFinishing() || isDestroyed()) {
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle("Error")
                .setMessage(NativeAuthSupport.describe(throwable))
                .setPositiveButton("OK", null)
                .show();
    }

    @Override
    public void finishWithUserInfo(UserInfo userInfo) {
        MainApplication.setNativeAuthUserInfo(userInfo);
        setResult(RESULT_OK);
        finish();
    }

    @Override
    public void finishWithMessage(String message) {
        if (isFinishing() || isDestroyed()) {
            return;
        }
        new AlertDialog.Builder(this)
                .setMessage(message)
                .setPositiveButton("OK", (dialog, which) -> finish())
                .setOnCancelListener(dialog -> finish())
                .show();
    }
}
