package com.oursky.authgeartest.nativeauth;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.Toolbar;

import com.oursky.authgeartest.R;

// Authenticate in the app's own UI with the Authflow API, without a browser.
//
// Each flow file starts with the authgear.yaml config it needs. Paste the items of each
// file under the matching list of one `authentication_flow:` key, and add the project
// config below, which every flow needs:
//
// identity:
//   login_id:
//     keys:
//     - type: email
//     - type: phone
// authentication:
//   identities: [login_id, anonymous]
//   primary_authenticators: [password, oob_otp_email, oob_otp_sms]
//   secondary_authenticators: [oob_otp_sms]
//   secondary_authentication_mode: if_exists
// authenticator:
//   oob_otp:
//     email:
//       # Email OTP becomes a login link. This also affects Auth UI.
//       email_otp_mode: login_link
//     sms:
//       # Without this, SMS steps first ask to choose between WhatsApp and SMS.
//       phone_otp_mode: sms
//
// The client must be a first-party client. If it has x_authentication_flow_allowlist,
// list these flow names in it.
//
// The passkey steps of the email + password flow need more config: see NativeAuthPasskey.java.
public class NativeAuthActivity extends AppCompatActivity {
    static final String EXTRA_CONFIGURED = "configured";
    static final String EXTRA_AUTHENTICATED = "authenticated";
    static final String EXTRA_ANONYMOUS = "anonymous";

    /** The extras that say what the main screen knows, which decides what the list enables. */
    public static Intent newIntent(android.content.Context context, boolean configured, boolean authenticated, boolean anonymous) {
        Intent intent = new Intent(context, NativeAuthActivity.class);
        intent.putExtra(EXTRA_CONFIGURED, configured);
        intent.putExtra(EXTRA_AUTHENTICATED, authenticated);
        intent.putExtra(EXTRA_ANONYMOUS, anonymous);
        return intent;
    }

    // A flow that signed the user in closes this screen too, so the main screen shows the user.
    private final ActivityResultLauncher<Intent> flowLauncher = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(),
            result -> {
                if (result.getResultCode() == RESULT_OK) {
                    setResult(RESULT_OK);
                    finish();
                }
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_native_auth);
        Toolbar toolbar = findViewById(R.id.toolbar);
        setSupportActionBar(toolbar);
        setTitle("Authenticate Natively");

        boolean configured = getIntent().getBooleanExtra(EXTRA_CONFIGURED, false);
        boolean authenticated = getIntent().getBooleanExtra(EXTRA_AUTHENTICATED, false);
        boolean anonymous = getIntent().getBooleanExtra(EXTRA_ANONYMOUS, false);

        LinearLayout flows = findViewById(R.id.flows);
        String group = null;
        for (NativeAuthFlowKind kind : NativeAuthFlowKind.values()) {
            if (!kind.group.equals(group)) {
                group = kind.group;
                TextView header = new TextView(this);
                header.setText(group);
                header.setTextSize(16);
                header.setPadding(0, 24, 0, 8);
                flows.addView(header);
            }
            Button button = new Button(this);
            button.setText(kind.title);
            button.setEnabled(isEnabled(kind, configured, authenticated, anonymous));
            button.setOnClickListener((View view) -> {
                Intent intent = new Intent(this, NativeAuthFlowActivity.class);
                intent.putExtra(NativeAuthFlowActivity.EXTRA_FLOW, kind.name());
                flowLauncher.launch(intent);
            });
            flows.addView(button);
        }
    }

    private static boolean isEnabled(NativeAuthFlowKind kind, boolean configured, boolean authenticated, boolean anonymous) {
        switch (kind.condition) {
            case CONFIGURED:
                return configured;
            case NOT_AUTHENTICATED:
                return configured && !authenticated;
            case ANONYMOUS:
                return configured && authenticated && anonymous;
            default:
                return configured && authenticated && !anonymous;
        }
    }
}
