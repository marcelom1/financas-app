package br.marcelo.financas;

import android.Manifest;
import android.app.Activity;
import android.app.NotificationManager;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.PowerManager;
import android.os.CancellationSignal;
import android.app.KeyguardManager;
import android.hardware.biometrics.BiometricManager;
import android.hardware.biometrics.BiometricPrompt;
import android.provider.Settings;
import android.util.Base64;
import android.view.View;
import android.webkit.JavascriptInterface;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import android.app.PendingIntent;
import android.content.pm.PackageInstaller;
import org.json.JSONObject;
import java.net.URLEncoder;

public class MainActivity extends Activity {
    /** O app carrega as telas do GitHub Pages: atualizações das telas chegam sem reinstalar. */
    static final String BASE = "https://marcelom1.github.io/financas-app/";
    private static final int PICK_FILE = 1, TAKE_PHOTO = 3, SAVE_FILE = 4, VOICE = 5, GOOGLE = 6;
    private String pendingSave;    // texto do arquivo esperando o usuário escolher onde salvar

    /** Tela aberta no momento (null quando o app está em segundo plano). */
    static MainActivity active;
    private WebView web;
    private ValueCallback<Uri[]> fileCallback;
    private String pendingJs;      // JS a rodar quando a página terminar de carregar
    private boolean pageReady;

    private android.widget.FrameLayout root;
    private android.widget.LinearLayout rescue;      // tela de recuperação (quando o app não abre)
    private boolean jsReady, restoring;
    private final android.os.Handler ui = new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable watchdog = () -> { if (!jsReady) showRescue(); };
    static final int BG = 0xFF0B1110;

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        getWindow().getDecorView().setBackgroundColor(BG);
        root = new android.widget.FrameLayout(this);
        root.setBackgroundColor(BG);
        setContentView(root);
        createWeb();

        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 2);
        BankListener.ensureChannel(this);

        load(BASE + queryFor(getIntent()));
    }

    /** Carrega a página e arma o detector de travamento (12s sem a página dizer "estou pronta"). */
    private void load(String url) {
        jsReady = false; pageReady = false;
        ui.removeCallbacks(watchdog);
        ui.postDelayed(watchdog, 12_000);
        web.loadUrl(url);
    }

    private void createWeb() {
        if (web != null) { root.removeView(web); try { web.destroy(); } catch (Exception ignored) { } }
        web = new WebView(this);
        web.setBackgroundColor(BG);
        root.addView(web, 0, new android.widget.FrameLayout.LayoutParams(-1, -1));

        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setCacheMode(WebSettings.LOAD_DEFAULT);
        s.setUserAgentString(s.getUserAgentString() + " FinancasAndroid/" + BuildConfigVersion());
        web.addJavascriptInterface(new Bridge(), "Android");

        web.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest req) {
                String url = req.getUrl().toString();
                if (url.startsWith(BASE)) return false;
                try { startActivity(new Intent(Intent.ACTION_VIEW, req.getUrl())); } catch (Exception ignored) { }
                return true;  // links de fora abrem no navegador
            }
            @Override
            public void onPageFinished(WebView v, String url) {
                pageReady = true;
                if (restoring) { restoring = false; restoreBackup(); return; }
                if (pendingJs != null) { v.evaluateJavascript(pendingJs, null); pendingJs = null; }
            }
            @Override  // a parte que desenha as telas travou/morreu: recria em vez de ficar congelado
            public boolean onRenderProcessGone(WebView v, android.webkit.RenderProcessGoneDetail d) {
                ui.post(() -> { createWeb(); load(BASE); });
                return true;
            }
        });
        web.setWebChromeClient(new WebChromeClient() {
            @Override  // permite o botão "Ler print" escolher uma imagem
            public boolean onShowFileChooser(WebView v, ValueCallback<Uri[]> cb, FileChooserParams params) {
                if (fileCallback != null) fileCallback.onReceiveValue(null);
                fileCallback = cb;
                // só imagem quando a página pedir imagem (Ler print); senão qualquer arquivo (ex.: fatura CSV)
                boolean onlyImg = true;
                for (String t : params.getAcceptTypes()) if (t != null && !t.isEmpty() && !t.startsWith("image")) onlyImg = false;
                if (onlyImg && params.isCaptureEnabled()) {       // "Tirar foto": abre a câmera direto, sem passar pela galeria
                    try {
                        ApkProvider.photoFile(MainActivity.this).delete();
                        Uri out = Uri.parse("content://" + getPackageName() + ".apk/foto.jpg");
                        Intent cam = new Intent(android.provider.MediaStore.ACTION_IMAGE_CAPTURE)
                                .putExtra(android.provider.MediaStore.EXTRA_OUTPUT, out)
                                .addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION | Intent.FLAG_GRANT_READ_URI_PERMISSION);
                        cam.setClipData(ClipData.newRawUri("foto", out));
                        startActivityForResult(cam, TAKE_PHOTO);
                        return true;
                    } catch (Exception e) { /* sem app de câmera: cai na galeria */ }
                }
                Intent i = new Intent(Intent.ACTION_GET_CONTENT).addCategory(Intent.CATEGORY_OPENABLE).setType(onlyImg ? "image/*" : "*/*");
                try { startActivityForResult(Intent.createChooser(i, onlyImg ? "Escolha o print" : "Escolha o arquivo"), PICK_FILE); }
                catch (Exception e) { fileCallback = null; return false; }
                return true;
            }
        });
    }

    /* ---------- recuperação ---------- */
    private void showRescue() {
        if (rescue != null) { rescue.setVisibility(android.view.View.VISIBLE); return; }
        rescue = new android.widget.LinearLayout(this);
        rescue.setOrientation(android.widget.LinearLayout.VERTICAL);
        rescue.setGravity(android.view.Gravity.CENTER);
        rescue.setBackgroundColor(BG);
        int pad = (int) (28 * getResources().getDisplayMetrics().density);
        rescue.setPadding(pad, pad, pad, pad);
        android.widget.TextView t = new android.widget.TextView(this);
        t.setText("O app está demorando para abrir");
        t.setTextColor(0xFFE8EFED); t.setTextSize(20); t.setGravity(android.view.Gravity.CENTER);
        android.widget.TextView d = new android.widget.TextView(this);
        d.setText("\nConfira a internet e tente de novo. Se não resolver, toque em Reparar: limpa a cópia guardada do app e mantém sua conexão, PIN e lançamentos não enviados.\n");
        d.setTextColor(0xFF8FA09B); d.setTextSize(15); d.setGravity(android.view.Gravity.CENTER);
        rescue.addView(t); rescue.addView(d);
        rescue.addView(button("Tentar de novo", v -> { rescue.setVisibility(android.view.View.GONE); load(BASE); }));
        rescue.addView(button("Reparar app", v -> repair()));
        rescue.addView(button("Abrir no navegador", v -> { try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(BASE))); } catch (Exception ignored) { } }));
        root.addView(rescue, new android.widget.FrameLayout.LayoutParams(-1, -1));
    }

    private android.widget.Button button(String label, android.view.View.OnClickListener l) {
        android.widget.Button b = new android.widget.Button(this);
        b.setText(label); b.setAllCaps(false); b.setOnClickListener(l);
        android.widget.LinearLayout.LayoutParams lp = new android.widget.LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = (int) (10 * getResources().getDisplayMetrics().density);
        b.setLayoutParams(lp);
        return b;
    }

    /** Limpa cache, service worker e armazenamento da página; depois devolve a cópia de segurança (conexão, PIN, preferências, pendentes). */
    private void repair() {
        if (rescue != null) rescue.setVisibility(android.view.View.GONE);
        try { if (Build.VERSION.SDK_INT >= 29 && web.getWebViewRenderProcess() != null) web.getWebViewRenderProcess().terminate(); } catch (Exception ignored) { }
        createWeb();
        try { web.clearCache(true); } catch (Exception ignored) { }
        try { android.webkit.WebStorage.getInstance().deleteAllData(); } catch (Exception ignored) { }
        restoring = true;
        ui.postDelayed(() -> load(BASE + "?repair=1"), 600);
    }

    private void restoreBackup() {
        String b = getSharedPreferences("financas", 0).getString("ls_backup", "{}");
        web.evaluateJavascript("(function(b){try{localStorage.clear();for(var k in b)localStorage.setItem(k,b[k]);}catch(e){}"
                + "navigator.serviceWorker&&navigator.serviceWorker.getRegistrations().then(function(rs){rs.forEach(function(r){r.unregister()})});"
                + "location.replace(location.pathname);})(" + b + ")", null);
    }

    private String BuildConfigVersion() {
        try { return getPackageManager().getPackageInfo(getPackageName(), 0).versionName; } catch (Exception e) { return "?"; }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        String q = queryFor(intent);
        if (!q.isEmpty()) load(BASE + q);
    }

    @Override
    protected void onPause() {
        super.onPause();
        active = null;
        if (pageReady) web.evaluateJavascript("window.onAndroidPause && onAndroidPause()", null);
    }

    /** Desbloqueio com digital/rosto ou com a senha/padrão de bloqueio do celular. */
    private void doAuth() {
        try {
            BiometricPrompt.Builder b = new BiometricPrompt.Builder(this)
                    .setTitle("Nossas Finanças")
                    .setSubtitle("Desbloqueie para ver as finanças");
            if (Build.VERSION.SDK_INT >= 30) {
                b.setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_WEAK | BiometricManager.Authenticators.DEVICE_CREDENTIAL);
            } else {
                b.setDeviceCredentialAllowed(true);
            }
            b.build().authenticate(new CancellationSignal(), getMainExecutor(), new BiometricPrompt.AuthenticationCallback() {
                @Override public void onAuthenticationSucceeded(BiometricPrompt.AuthenticationResult r) { js("window.onAuthResult && onAuthResult(true)"); }
                @Override public void onAuthenticationError(int code, CharSequence msg) {
                    js("window.onAuthResult && onAuthResult(false, " + JSONObject.quote(msg == null ? "" : msg.toString()) + ")");
                }
            });
        } catch (Exception e) {
            js("window.onAuthResult && onAuthResult(false, " + JSONObject.quote(String.valueOf(e.getMessage())) + ")");
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        active = this;
        if (pageReady) web.evaluateJavascript("window.onAndroidResume && onAndroidResume()", null);
    }

    /** Converte o que abriu o app (notificação, compartilhar texto/print) em parâmetros para a página. */
    private String queryFor(Intent it) {
        if (it == null) return "";
        try {
            Uri data = it.getData();
            if (data != null && "financas".equals(data.getScheme()) && "notif".equals(data.getHost())) {
                return "?notif=" + URLEncoder.encode(data.getLastPathSegment(), "UTF-8");
            }
            if (Intent.ACTION_SEND.equals(it.getAction())) {
                String type = it.getType() == null ? "" : it.getType();
                Uri stream = it.getParcelableExtra(Intent.EXTRA_STREAM);
                if (stream != null && !type.startsWith("image/")) {
                    // arquivo compartilhado (ex.: fatura .csv): entrega para a tela de importação
                    String js = "window.receiveSharedFile && receiveSharedFile(" + JSONObject.quote(fileName(stream)) + ",'" + readBase64(stream) + "')";
                    if (pageReady) web.evaluateJavascript(js, null); else pendingJs = js;
                    return "";
                }
                if (type.startsWith("text/")) {
                    String t = it.getStringExtra(Intent.EXTRA_TEXT);
                    if (t != null) return "?texto=" + URLEncoder.encode(t, "UTF-8");
                } else if (type.startsWith("image/")) {
                    Uri u = it.getParcelableExtra(Intent.EXTRA_STREAM);
                    if (u != null) {
                        String js = "window.receiveSharedImage && receiveSharedImage('data:" + type + ";base64," + readBase64(u) + "')";
                        if (pageReady) web.evaluateJavascript(js, null); else pendingJs = js;
                    }
                }
            }
        } catch (Exception ignored) { }
        return "";
    }

    private String fileName(Uri u) {
        try (android.database.Cursor c = getContentResolver().query(u, new String[]{android.provider.OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (c != null && c.moveToFirst()) return c.getString(0);
        } catch (Exception ignored) { }
        return "arquivo.csv";
    }

    private String readBase64(Uri u) throws Exception {
        try (InputStream in = getContentResolver().openInputStream(u); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buf = new byte[16384]; int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            return Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP);
        }
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == GOOGLE) { respostaClassica(data); return; }
        if (req == TAKE_PHOTO && fileCallback != null) {
            java.io.File f = ApkProvider.photoFile(this);
            Uri[] result = (res == RESULT_OK && f.exists() && f.length() > 0) ? new Uri[]{Uri.parse("content://" + getPackageName() + ".apk/foto.jpg")} : null;
            fileCallback.onReceiveValue(result);
            fileCallback = null;
            return;
        }
        if (req == VOICE) {
            java.util.ArrayList<String> said = res == RESULT_OK && data != null ? data.getStringArrayListExtra(android.speech.RecognizerIntent.EXTRA_RESULTS) : null;
            js("window.onVoice && onVoice(" + (said == null || said.isEmpty() ? "null" : JSONObject.quote(said.get(0))) + ")");
            return;
        }
        if (req == SAVE_FILE) {
            String text = pendingSave; pendingSave = null;
            boolean ok = false;
            if (res == RESULT_OK && data != null && data.getData() != null && text != null) {
                try (OutputStream out = getContentResolver().openOutputStream(data.getData())) {
                    out.write(text.getBytes(java.nio.charset.StandardCharsets.UTF_8)); ok = true;
                } catch (Exception e) { ok = false; }
            }
            js("window.onFileSaved && onFileSaved(" + (ok ? "true" : (res == RESULT_OK ? "false" : "null")) + ")");
            return;
        }
        if (req == PICK_FILE && fileCallback != null) {
            Uri[] result = (res == RESULT_OK && data != null && data.getData() != null) ? new Uri[]{data.getData()} : null;
            fileCallback.onReceiveValue(result);
            fileCallback = null;
        }
    }

    @Override
    public void onBackPressed() {
        if (pageReady) web.evaluateJavascript("window.onAndroidBack ? onAndroidBack() : false", v -> {
            if (!"true".equals(v)) { if (web.canGoBack()) web.goBack(); else finish(); }
        });
        else super.onBackPressed();
    }

    private boolean hasNotifAccess() {
        String flat = Settings.Secure.getString(getContentResolver(), "enabled_notification_listeners");
        return flat != null && flat.contains(new ComponentName(this, BankListener.class).flattenToString());
    }

    void js(String code) { runOnUiThread(() -> web.evaluateJavascript(code, null)); }

    /** Janela de voz do próprio celular (não precisa de permissão de microfone no app). Devolve o texto em onVoice. */
    void voice() {
        runOnUiThread(() -> {
            Intent i = new Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                    .putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL, android.speech.RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    .putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE, "pt-BR")
                    .putExtra(android.speech.RecognizerIntent.EXTRA_PROMPT, "Pode falar");
            try { startActivityForResult(i, VOICE); }
            catch (Exception e) { js("window.onVoice && onVoice(null, 'Este celular não tem reconhecimento de voz. Use o microfone do teclado')"); }
        });
    }

    /** "Salvar como" do Android (Downloads, Drive...): o WebView não salva downloads sozinho. */
    void saveFile(String name, String text) {
        runOnUiThread(() -> {
            pendingSave = text;
            Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                    .setType("application/json").putExtra(Intent.EXTRA_TITLE, name);
            try { startActivityForResult(i, SAVE_FILE); }
            catch (Exception e) { pendingSave = null; js("window.onFileSaved && onFileSaved(false)"); }
        });
    }

    /** Login com Google pela janela nativa (Credential Manager). Devolve o idToken para as telas, que entram no Firebase com ele. */
    void googleSignIn(String webClientId) {
        runOnUiThread(() -> {
            if (loginErro != null) { loginClassico(webClientId, loginErro); return; }   // a janela nova já falhou nesta sessão
            try {
                androidx.credentials.CredentialManager cm = androidx.credentials.CredentialManager.create(this);
                com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption opt =
                        new com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption.Builder(webClientId).build();
                androidx.credentials.GetCredentialRequest req = new androidx.credentials.GetCredentialRequest.Builder().addCredentialOption(opt).build();
                cm.getCredentialAsync(this, req, new CancellationSignal(), ui::post,
                        new androidx.credentials.CredentialManagerCallback<androidx.credentials.GetCredentialResponse, androidx.credentials.exceptions.GetCredentialException>() {
                    @Override public void onResult(androidx.credentials.GetCredentialResponse r) {
                        androidx.credentials.Credential c = r.getCredential();
                        if (c instanceof androidx.credentials.CustomCredential
                                && com.google.android.libraries.identity.googleid.GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL.equals(c.getType())) {
                            try {
                                String token = com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
                                        .createFrom(((androidx.credentials.CustomCredential) c).getData()).getIdToken();
                                googleResult(token, null);
                            } catch (Throwable e) { googleResult(null, "Login do Google inválido: " + e.getMessage()); }
                        } else googleResult(null, "O Google devolveu um tipo de login inesperado");
                    }
                    @Override public void onError(androidx.credentials.exceptions.GetCredentialException e) {
                        boolean cancel = e instanceof androidx.credentials.exceptions.GetCredentialCancellationException;
                        String m = e.getType() + ": " + e.getMessage();
                        // "cancelado" pode ter sido a pessoa: só troca de janela na próxima tentativa
                        if (cancel) { loginErro = m; googleResult(null, "cancelado: " + e.getMessage()); } else loginClassico(webClientId, m);
                    }
                });
            } catch (Throwable e) { loginClassico(webClientId, e.toString()); }
        });
    }
    private String loginErro;                       // por que a janela nova falhou
    /** Segundo caminho: a janela clássica do Google Play Services (igual ao app de compras). A resposta chega em onActivityResult. */
    @SuppressWarnings("deprecation")
    private void loginClassico(String webClientId, String motivo) {
        loginErro = motivo;
        try {
            com.google.android.gms.auth.api.signin.GoogleSignInClient g = com.google.android.gms.auth.api.signin.GoogleSignIn.getClient(this,
                    new com.google.android.gms.auth.api.signin.GoogleSignInOptions.Builder(com.google.android.gms.auth.api.signin.GoogleSignInOptions.DEFAULT_SIGN_IN)
                            .requestIdToken(webClientId).requestEmail().build());
            g.signOut().addOnCompleteListener(this, t -> {
                try { startActivityForResult(g.getSignInIntent(), GOOGLE); } catch (Throwable e) { googleResult(null, motivo + " | " + e); }
            });
        } catch (Throwable e) { googleResult(null, motivo + " | " + e); }
    }
    @SuppressWarnings("deprecation")
    private void respostaClassica(Intent data) {
        try {
            String token = com.google.android.gms.auth.api.signin.GoogleSignIn.getSignedInAccountFromIntent(data)
                    .getResult(com.google.android.gms.common.api.ApiException.class).getIdToken();
            googleResult(token, token == null ? "google sem token | " + loginErro : null);
        } catch (com.google.android.gms.common.api.ApiException e) {
            googleResult(null, (e.getStatusCode() == 12501 ? "cancelado: " : "") + "google " + e.getStatusCode() + " | " + loginErro);
        } catch (Throwable e) { googleResult(null, e + " | " + loginErro); }
    }
    private void googleResult(String token, String err) {
        js("window.onGoogleToken && onGoogleToken(" + (token == null ? "null" : JSONObject.quote(token)) + ", " + (err == null ? "null" : JSONObject.quote(err)) + ")");
    }

    /** Baixa o APK novo do Release (no financas-app, público) e pede ao Android para instalar por cima. */
    private void doUpdate(String assetUrl, String token) {
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(assetUrl).openConnection();
            c.setInstanceFollowRedirects(false);
            if (token != null && !token.isEmpty()) c.setRequestProperty("Authorization", "Bearer " + token);   // repositório público: token é opcional
            c.setRequestProperty("Accept", "application/octet-stream");
            c.setRequestProperty("X-GitHub-Api-Version", "2022-11-28");
            int code = c.getResponseCode();
            if (code >= 300 && code < 400) {            // o GitHub redireciona para o arquivo; esse link não leva o token
                String loc = c.getHeaderField("Location");
                c.disconnect();
                c = (HttpURLConnection) new URL(loc).openConnection();
                code = c.getResponseCode();
            }
            if (code != 200) throw new Exception("HTTP " + code);
            long total = c.getContentLengthLong();

            java.io.File f = ApkProvider.apkFile(this);
            f.getParentFile().mkdirs();
            try (InputStream in = c.getInputStream(); OutputStream out = new java.io.FileOutputStream(f)) {
                byte[] buf = new byte[65536]; long done = 0; int n, last = -1;
                while ((n = in.read(buf)) > 0) {
                    out.write(buf, 0, n); done += n;
                    if (total > 0) { int p = (int) (done * 99 / total); if (p != last) { last = p; js("window.onUpdateProgress && onUpdateProgress(" + p + ")"); } }
                }
            }
            // abre o instalador padrão do Android com o APK baixado
            Uri uri = Uri.parse("content://" + getPackageName() + ".apk/Financas.apk");
            Intent install = new Intent(Intent.ACTION_VIEW)
                    .setDataAndType(uri, "application/vnd.android.package-archive")
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
            runOnUiThread(() -> startActivity(install));
            js("window.onUpdateProgress && onUpdateProgress(100)");
        } catch (Exception e) {
            String m = e.getMessage() == null ? e.toString() : e.getMessage();
            js("window.onUpdateError && onUpdateError(" + JSONObject.quote(m) + ")");
        } finally {
            if (c != null) c.disconnect();
        }
    }

    /** Funções que a página chama via window.Android */
    class Bridge {
        @JavascriptInterface public String getPending() { return Store.list(MainActivity.this).toString(); }
        @JavascriptInterface public void ready() { ui.post(() -> { jsReady = true; ui.removeCallbacks(watchdog); if (rescue != null) rescue.setVisibility(android.view.View.GONE); }); }
        @JavascriptInterface public void backup(String json) {
            try { new JSONObject(json); getSharedPreferences("financas", 0).edit().putString("ls_backup", json).apply(); } catch (Exception ignored) { }
        }
        @JavascriptInterface public boolean claimPending(String id) { return Store.remove(MainActivity.this, id); }
        @JavascriptInterface public void removePending(String id) {
            Store.remove(MainActivity.this, id);
            ((NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE)).cancel(id.hashCode());
        }
        @JavascriptInterface public void clearPending() {
            Store.clear(MainActivity.this);
            ((NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE)).cancelAll();
        }
        @JavascriptInterface public boolean hasNotifAccess() { return MainActivity.this.hasNotifAccess(); }
        @JavascriptInterface public void openNotifSettings() {
            runOnUiThread(() -> {
                try { startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)); }
                catch (Exception e) { startActivity(new Intent(Settings.ACTION_SETTINGS)); }
            });
        }
        @JavascriptInterface public void openAppInfo() {
            runOnUiThread(() -> startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName()))));
        }
        @JavascriptInterface public String getClipboard() {
            try {
                ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                ClipData clip = cm.getPrimaryClip();
                if (clip == null || clip.getItemCount() == 0) return "";
                CharSequence t = clip.getItemAt(0).coerceToText(MainActivity.this);
                return t == null ? "" : t.toString();
            } catch (Exception e) { return ""; }
        }
        @JavascriptInterface public String version() { return BuildConfigVersion(); }
        @JavascriptInterface public boolean canInstall() {
            return Build.VERSION.SDK_INT < 26 || getPackageManager().canRequestPackageInstalls();
        }
        @JavascriptInterface public void openInstallPermission() {
            runOnUiThread(() -> {
                try { startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + getPackageName()))); }
                catch (Exception e) { startActivity(new Intent(Settings.ACTION_SETTINGS)); }
            });
        }
        @JavascriptInterface public boolean isIgnoringBattery() {
            if (Build.VERSION.SDK_INT < 23) return true;
            PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
            return pm.isIgnoringBatteryOptimizations(getPackageName());
        }
        @JavascriptInterface public void requestIgnoreBattery() {
            runOnUiThread(() -> {
                try { startActivity(new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:" + getPackageName()))); }
                catch (Exception e) {
                    try { startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)); }
                    catch (Exception e2) { startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName()))); }
                }
            });
        }
        @JavascriptInterface public boolean canAuth() {
            if (Build.VERSION.SDK_INT < 29) return false;
            KeyguardManager km = (KeyguardManager) getSystemService(Context.KEYGUARD_SERVICE);
            return km != null && km.isDeviceSecure();
        }
        @JavascriptInterface public void authenticate() { runOnUiThread(MainActivity.this::doAuth); }
        @JavascriptInterface public void setReminders(String json) { Reminders.set(MainActivity.this, json); }
        @JavascriptInterface public void voice() { MainActivity.this.voice(); }
        @JavascriptInterface public void saveFile(String name, String text) { MainActivity.this.saveFile(name, text); }
        @JavascriptInterface public void share(String text) {
            runOnUiThread(() -> {
                Intent send = new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text);
                try { startActivity(Intent.createChooser(send, "Compartilhar o app")); } catch (Exception ignored) { }
            });
        }
        @JavascriptInterface public void googleSignIn(String webClientId) { MainActivity.this.googleSignIn(webClientId); }
        @JavascriptInterface public void installUpdate(String assetUrl, String token) {
            new Thread(() -> doUpdate(assetUrl, token)).start();
        }
    }
}
