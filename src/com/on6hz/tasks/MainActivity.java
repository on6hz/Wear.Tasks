package com.on6hz.tasks;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.os.Build;
import android.os.Bundle;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.os.VibratorManager;
import android.speech.RecognizerIntent;
import android.text.InputType;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;

/**
 * Minimal single-Activity Wear OS webhook sender.
 * Opens system voice input (with keyboard toggle) on launch, posts value1 to IFTTT,
 * vibrates on success or shows Toast "0" on failure, and exits the process immediately.
 */
public final class MainActivity extends Activity {

    private static final String WEBHOOK_URL =
            "https://maker.ifttt.com/trigger/task/with/key/bTPVuAjpAD88RoQZJy0JGp";
    private static final int REQUEST_SPEECH = 1001;
    private static final int TIMEOUT_MS = 5000;
    private static final long VIBRATE_MS = 70L;
    private static final long EXIT_DELAY_MS = 120L;

    private FrameLayout root;
    private boolean isSending;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);
        setContentView(root);

        launchVoiceInput();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        if (!isSending) {
            launchVoiceInput();
        }
    }

    private void launchVoiceInput() {
        Intent intent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        intent.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1);
        try {
            startActivityForResult(intent, REQUEST_SPEECH);
        } catch (ActivityNotFoundException e) {
            showInlineKeyboardFallback();
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != REQUEST_SPEECH) {
            return;
        }
        if (resultCode == RESULT_OK && data != null) {
            ArrayList<String> results =
                    data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
            if (results != null && !results.isEmpty()) {
                String text = results.get(0);
                if (text != null) {
                    text = text.trim();
                    if (!text.isEmpty()) {
                        sendTask(text);
                        return;
                    }
                }
            }
        }
        terminateApp();
    }

    private void showInlineKeyboardFallback() {
        final EditText input = new EditText(this);
        input.setSingleLine(true);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        input.setImeOptions(EditorInfo.IME_ACTION_SEND);
        input.setTextColor(Color.WHITE);
        input.setHintTextColor(0xFF888888);
        input.setHint("Task");
        input.setBackgroundColor(Color.BLACK);
        input.setGravity(Gravity.CENTER);
        input.setPadding(32, 24, 32, 24);

        input.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            @Override
            public boolean onEditorAction(TextView v, int actionId, KeyEvent event) {
                boolean isEnter = event != null
                        && event.getKeyCode() == KeyEvent.KEYCODE_ENTER
                        && event.getAction() == KeyEvent.ACTION_DOWN;
                if (actionId == EditorInfo.IME_ACTION_SEND
                        || actionId == EditorInfo.IME_ACTION_DONE
                        || isEnter) {
                    String text = input.getText().toString().trim();
                    if (!text.isEmpty()) {
                        hideKeyboard(input);
                        input.setVisibility(View.GONE);
                        sendTask(text);
                    } else {
                        terminateApp();
                    }
                    return true;
                }
                return false;
            }
        });

        root.addView(input, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER));

        input.requestFocus();
        input.post(new Runnable() {
            @Override
            public void run() {
                InputMethodManager imm =
                        (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
                if (imm != null) {
                    imm.showSoftInput(input, InputMethodManager.SHOW_IMPLICIT);
                }
            }
        });
    }

    private void hideKeyboard(View view) {
        InputMethodManager imm =
                (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) {
            imm.hideSoftInputFromWindow(view.getWindowToken(), 0);
        }
    }

    private void sendTask(final String text) {
        if (isSending) {
            return;
        }
        isSending = true;

        new Thread(new Runnable() {
            @Override
            public void run() {
                boolean success = false;
                HttpURLConnection conn = null;
                try {
                    byte[] body = ("value1=" + URLEncoder.encode(text, "UTF-8"))
                            .getBytes(StandardCharsets.UTF_8);

                    URL url = new URL(WEBHOOK_URL);
                    conn = (HttpURLConnection) url.openConnection();
                    conn.setRequestMethod("POST");
                    conn.setConnectTimeout(TIMEOUT_MS);
                    conn.setReadTimeout(TIMEOUT_MS);
                    conn.setDoOutput(true);
                    conn.setUseCaches(false);
                    conn.setRequestProperty(
                            "Content-Type",
                            "application/x-www-form-urlencoded; charset=UTF-8");
                    conn.setFixedLengthStreamingMode(body.length);

                    try (OutputStream os = conn.getOutputStream()) {
                        os.write(body);
                    }

                    int code = conn.getResponseCode();
                    drainStream(code >= 400 ? conn.getErrorStream() : conn.getInputStream());
                    success = code >= 200 && code < 300;
                } catch (Exception ignored) {
                } finally {
                    if (conn != null) {
                        conn.disconnect();
                    }
                }

                final boolean ok = success;
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (ok) {
                            vibrateSuccess();
                        } else {
                            Toast.makeText(getApplicationContext(), "0", Toast.LENGTH_SHORT).show();
                        }
                        root.postDelayed(new Runnable() {
                            @Override
                            public void run() {
                                terminateApp();
                            }
                        }, EXIT_DELAY_MS);
                    }
                });
            }
        }, "webhook-post").start();
    }

    private void vibrateSuccess() {
        Vibrator vibrator;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            VibratorManager vm =
                    (VibratorManager) getSystemService(Context.VIBRATOR_MANAGER_SERVICE);
            vibrator = vm != null ? vm.getDefaultVibrator() : null;
        } else {
            vibrator = (Vibrator) getSystemService(Context.VIBRATOR_SERVICE);
        }
        if (vibrator != null && vibrator.hasVibrator()) {
            vibrator.vibrate(VibrationEffect.createOneShot(
                    VIBRATE_MS, VibrationEffect.DEFAULT_AMPLITUDE));
        }
    }

    private static void drainStream(InputStream stream) {
        if (stream == null) {
            return;
        }
        byte[] buf = new byte[256];
        try {
            while (stream.read(buf) != -1) {
                // Drain response body so connection closes cleanly
            }
        } catch (IOException ignored) {
        } finally {
            try {
                stream.close();
            } catch (IOException ignored) {
            }
        }
    }

    @Override
    public void onBackPressed() {
        terminateApp();
    }

    private void terminateApp() {
        if (!isFinishing()) {
            finishAndRemoveTask();
        }
        System.exit(0);
    }
}
