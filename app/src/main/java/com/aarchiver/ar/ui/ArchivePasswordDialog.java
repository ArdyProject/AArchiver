package com.aarchiver.ar.ui;

import android.app.Activity;
import android.app.AlertDialog;
import android.text.Editable;
import android.text.method.HideReturnsTransformationMethod;
import android.text.method.PasswordTransformationMethod;
import android.view.LayoutInflater;
import android.view.View;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.TextView;

import com.aarchiver.ar.R;
import com.google.android.material.button.MaterialButton;

import java.util.Arrays;

/**
 * Asks for an archive password. The password lives only in a char[] that the receiver is responsible for
 * wiping; it is never logged or stored by this dialog, and the text field is cleared as soon as it is read.
 */
public final class ArchivePasswordDialog {

    public interface Callback {
        /** Called with a fresh array that the receiver owns and should wipe after copying. */
        void onPassword(char[] password);

        void onCancelled();
    }

    private ArchivePasswordDialog() {}

    public static void show(final Activity activity, String archiveName, boolean previousWasWrong,
                            final Callback callback) {
        if (activity.isFinishing() || activity.isDestroyed()) return;

        View view = LayoutInflater.from(activity).inflate(R.layout.dialog_archive_password, null);
        TextView tvMessage = view.findViewById(R.id.tv_pw_message);
        final EditText etInput = view.findViewById(R.id.et_pw_input);
        final TextView btnToggle = view.findViewById(R.id.btn_pw_toggle);
        TextView tvError = view.findViewById(R.id.tv_pw_error);
        MaterialButton btnCancel = view.findViewById(R.id.btn_pw_cancel);
        MaterialButton btnConfirm = view.findViewById(R.id.btn_pw_confirm);

        tvMessage.setText(activity.getString(R.string.archive_password_message, archiveName));
        tvError.setVisibility(previousWasWrong ? View.VISIBLE : View.GONE);

        final AlertDialog dialog = new AlertDialog.Builder(activity).setView(view).create();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
            dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE);
        }

        final boolean[] answered = new boolean[1];

        final boolean[] visible = new boolean[1];
        btnToggle.setOnClickListener(v -> {
            visible[0] = !visible[0];
            etInput.setTransformationMethod(visible[0]
                    ? HideReturnsTransformationMethod.getInstance()
                    : PasswordTransformationMethod.getInstance());
            etInput.setSelection(etInput.getText().length());
            btnToggle.setText(visible[0] ? R.string.archive_password_hide : R.string.archive_password_show);
        });

        final Runnable submit = () -> {
            Editable text = etInput.getText();
            if (text == null || text.length() == 0) return;
            char[] chars = new char[text.length()];
            text.getChars(0, text.length(), chars, 0);
            text.clear();
            answered[0] = true;
            dialog.dismiss();
            try {
                callback.onPassword(chars);
            } finally {
                Arrays.fill(chars, '\0');
            }
        };

        btnConfirm.setOnClickListener(v -> submit.run());
        etInput.setOnEditorActionListener((v, actionId, event) -> {
            submit.run();
            return true;
        });
        btnCancel.setOnClickListener(v -> dialog.cancel());
        dialog.setOnDismissListener(d -> {
            etInput.getText().clear();
            if (!answered[0]) {
                answered[0] = true;
                callback.onCancelled();
            }
        });

        dialog.show();
        etInput.requestFocus();
    }
}
