package com.jarvis.assistant;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.speech.tts.TextToSpeech;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import android.service.voice.VoiceInteractionSession;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Locale;

public class AlizaVoiceInteractionSession
        extends VoiceInteractionSession {

    private final Handler handler = new Handler(Looper.getMainLooper());

    private TextView statusView;
    private TextView questionView;
    private Button listenButton;

    private SpeechRecognizer recognizer;
    private TextToSpeech tts;
    private boolean ttsReady = false;

    public AlizaVoiceInteractionSession(Context context) {
        super(context);
    }

    @Override
    public View onCreateContentView() {
        LinearLayout root = new LinearLayout(getContext());
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER);
        root.setPadding(40, 50, 40, 50);
        root.setBackgroundColor(0xFF10131B);

        TextView title = new TextView(getContext());
        title.setText("ALIZA AI");
        title.setTextSize(28);
        title.setTextColor(0xFFFFFFFF);
        title.setGravity(Gravity.CENTER);

        statusView = new TextView(getContext());
        statusView.setText("সিস্টেম প্রস্তুত");
        statusView.setTextSize(18);
        statusView.setTextColor(0xFF80CBC4);
        statusView.setGravity(Gravity.CENTER);
        statusView.setPadding(0, 35, 0, 20);

        questionView = new TextView(getContext());
        questionView.setText("কথা বলুন...");
        questionView.setTextSize(17);
        questionView.setTextColor(0xFFFFFFFF);
        questionView.setGravity(Gravity.CENTER);
        questionView.setPadding(0, 15, 0, 30);

        listenButton = new Button(getContext());
        listenButton.setText("আবার কথা বলুন");
        listenButton.setOnClickListener(v -> startListening());

        root.addView(title);
        root.addView(statusView);
        root.addView(questionView);
        root.addView(listenButton);

        tts = new TextToSpeech(getContext(), result -> {
            if (result == TextToSpeech.SUCCESS) {
                int languageResult = tts.setLanguage(
                    new Locale("bn", "IN")
                );
                ttsReady =
                    languageResult != TextToSpeech.LANG_MISSING_DATA
                    && languageResult != TextToSpeech.LANG_NOT_SUPPORTED;
            }
        });

        return root;
    }

    @Override
    public void onShow(Bundle args, int showFlags) {
        super.onShow(args, showFlags);
        handler.postDelayed(this::startListening, 500);
    }

    @Override
    public void onHide() {
        stopRecognizer();
        super.onHide();
    }

    private void startListening() {
        if (getContext().checkSelfPermission(Manifest.permission.RECORD_AUDIO)
                != PackageManager.PERMISSION_GRANTED) {
            updateStatus("ALIZA অ্যাপ খুলে Microphone permission দিন");
            return;
        }

        if (!SpeechRecognizer.isRecognitionAvailable(getContext())) {
            updateStatus("Speech Recognition পাওয়া যাচ্ছে না");
            return;
        }

        try {
            stopRecognizer();

            recognizer = SpeechRecognizer.createSpeechRecognizer(getContext());
            recognizer.setRecognitionListener(new RecognitionListener() {
                @Override
                public void onReadyForSpeech(Bundle params) {
                    updateStatus("শুনছি...");
                }

                @Override
                public void onBeginningOfSpeech() {
                    updateStatus("আপনার কথা শুনছি");
                }

                @Override
                public void onRmsChanged(float rmsdB) {}

                @Override
                public void onBufferReceived(byte[] buffer) {}

                @Override
                public void onEndOfSpeech() {
                    updateStatus("আপনার কথা বুঝছি...");
                }

                @Override
                public void onError(int error) {
                    updateStatus("শোনা যায়নি। আবার চেষ্টা করুন।");
                }

                @Override
                public void onResults(Bundle results) {
                    ArrayList<String> matches = results == null
                        ? null
                        : results.getStringArrayList(
                            SpeechRecognizer.RESULTS_RECOGNITION
                        );

                    if (matches == null || matches.isEmpty()) {
                        updateStatus("কথা বুঝতে পারিনি");
                        return;
                    }

                    String message = matches.get(0);
                    if (questionView != null) {
                        questionView.setText("আপনি: " + message);
                    }

                    sendToGemini(message);
                }

                @Override
                public void onPartialResults(Bundle partialResults) {}

                @Override
                public void onEvent(int eventType, Bundle params) {}
            });

            Intent intent = new Intent(
                RecognizerIntent.ACTION_RECOGNIZE_SPEECH
            );
            intent.putExtra(
                RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
            );
            intent.putExtra(
                RecognizerIntent.EXTRA_LANGUAGE,
                "bn-IN"
            );
            intent.putExtra(
                RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE,
                "bn-IN"
            );
            intent.putExtra(
                RecognizerIntent.EXTRA_PARTIAL_RESULTS,
                false
            );

            recognizer.startListening(intent);

        } catch (Exception error) {
            updateStatus("Microphone চালু করা যায়নি");
        }
    }

    private void sendToGemini(String message) {
        updateStatus("Gemini-এর সঙ্গে কথা বলছি...");

        new Thread(() -> {
            HttpURLConnection connection = null;

            try {
                URL url = new URL("http://127.0.0.1:3000/chat");
                connection = (HttpURLConnection) url.openConnection();
                connection.setRequestMethod("POST");
                connection.setConnectTimeout(7000);
                connection.setReadTimeout(30000);
                connection.setDoOutput(true);
                connection.setRequestProperty(
                    "Content-Type",
                    "application/json; charset=UTF-8"
                );

                JSONObject payload = new JSONObject();
                payload.put("message", message);
                payload.put("language", "bn-IN");

                try (OutputStream output = connection.getOutputStream()) {
                    output.write(
                        payload.toString().getBytes(StandardCharsets.UTF_8)
                    );
                }

                int code = connection.getResponseCode();
                InputStream stream = code >= 200 && code < 300
                    ? connection.getInputStream()
                    : connection.getErrorStream();

                if (stream == null) {
                    throw new Exception("Server response পাওয়া যায়নি");
                }

                StringBuilder body = new StringBuilder();

                try (BufferedReader reader = new BufferedReader(
                        new InputStreamReader(stream, StandardCharsets.UTF_8))) {
                    String line;
                    while ((line = reader.readLine()) != null) {
                        body.append(line);
                    }
                }

                JSONObject response = new JSONObject(body.toString());

                if (code < 200 || code >= 300) {
                    throw new Exception(
                        response.optString("error", "Gemini request failed")
                    );
                }

                String reply = response.optString("reply", "");

                if (reply.trim().isEmpty()) {
                    throw new Exception("Gemini খালি উত্তর দিয়েছে");
                }

                handler.post(() -> {
                    if (questionView != null) {
                        questionView.setText("ALIZA: " + reply);
                    }
                    updateStatus("উত্তর প্রস্তুত");
                    if (tts != null && ttsReady) {
                        tts.speak(
                            reply,
                            TextToSpeech.QUEUE_FLUSH,
                            null,
                            "ALIZA_REPLY"
                        );
                    }
                });

            } catch (Exception error) {
                handler.post(() -> updateStatus(
                    "Gemini Server পাওয়া যাচ্ছে না। Termux Server চালু করুন।"
                ));
            } finally {
                if (connection != null) {
                    connection.disconnect();
                }
            }
        }).start();
    }

    private void updateStatus(String message) {
        handler.post(() -> {
            if (statusView != null) {
                statusView.setText(message);
            }
        });
    }

    private void stopRecognizer() {
        if (recognizer != null) {
            try {
                recognizer.cancel();
                recognizer.destroy();
            } catch (Exception ignored) {}

            recognizer = null;
        }
    }
}
