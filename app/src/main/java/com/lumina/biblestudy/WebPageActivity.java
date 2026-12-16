package com.lumina.biblestudy;

import android.annotation.SuppressLint;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.speech.tts.Voice;
import android.widget.Toast;

import org.json.JSONArray;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.webkit.CookieManager;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.activity.ComponentActivity;
import androidx.activity.EdgeToEdge;
import androidx.activity.OnBackPressedCallback;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;

/**
 * In-app browser screen (used by "Meanings" to show a web search without leaving Lumina).
 * When asked, it finds Google's "AI Overview" on the results page and reads it aloud
 * with the user's chosen voice.
 */
public class WebPageActivity extends ComponentActivity {

    public static final String EXTRA_URL = "url";
    public static final String EXTRA_TITLE = "title";
    public static final String EXTRA_THEME = "theme";
    public static final String EXTRA_READ = "readOverview";
    public static final String EXTRA_VOICE = "voice";
    public static final String EXTRA_RATE = "rate";
    public static final String EXTRA_PITCH = "pitch";

    // Finds Google's AI Overview and expands it: taps the Overview's own "Show more"/"Show all"
    // buttons (finger-like tap, never buttons below the Overview), then reads the visible page text
    // from the "AI Overview" heading to Google's disclaimer / first result, with a page-structure backup.
    // Returns JSON {txt, dom, found, clicked, near, url}.
    private static final String FIND_OVERVIEW_JS =
        "(function(){try{\n" +
        "var re=/^\\s*AI Overview\\s*$/i;\n" +
        "var all=document.querySelectorAll('h1,h2,h3,div,span,strong,[role=heading]');var head=null;\n" +
        "for(var i=0;i<all.length;i++){var e=all[i];if(e.childElementCount<=3&&re.test(e.textContent||'')){head=e;break;}}\n" +
        "if(!head){for(var i2=0;i2<all.length;i2++){var e2=all[i2];if(e2.childElementCount<=4&&/^\\s*AI\\s+Overview\\s*$/i.test((e2.innerText||'').replace(/\\s+/g,' '))){head=e2;break;}}}\n" +
        "var titleEls=document.querySelectorAll('h3,[role=heading][aria-level=\"3\"]');var titles={};var firstResult=null;\n" +
        "for(var z=0;z<titleEls.length;z++){var tt=(titleEls[z].innerText||'').trim();if(tt&&!re.test(tt)){titles[tt]=1;if(!firstResult&&head&&(head.compareDocumentPosition(titleEls[z])&4))firstResult=titleEls[z];}}\n" +
        "var clicked=0;\n" +
        "if(head){window.__lumClicks=window.__lumClicks||0;\n" +
        "var cands=document.querySelectorAll('[role=button],button,a,div,span,g-expandable-content,[aria-expanded]');var seen=[];\n" +
        "for(var c=0;c<cands.length&&window.__lumClicks<6;c++){var el=cands[c];\n" +
        "if(!(head.compareDocumentPosition(el)&4))continue;\n" +
        "if(firstResult&&!(el.compareDocumentPosition(firstResult)&4))break;\n" +
        "var t=(el.textContent||'').replace(/\\s+/g,' ').trim();var al=(el.getAttribute('aria-label')||'').trim();\n" +
        "var isMore=/^(Show more|Show all|Expand|Read more|More)$/i.test(t)||/^(Show more|Show all|Expand|Read more)/i.test(al)||(el.getAttribute('aria-expanded')==='false'&&/more|all|expand/i.test(t+' '+al));\n" +
        "if(!isMore)continue;\n" +
        "var target=el.closest('[role=button],button,[jsaction],a')||el;\n" +
        "if(seen.indexOf(target)>=0||target.__lumDone)continue;seen.push(target);\n" +
        "var r=target.getBoundingClientRect();if(r.width===0&&r.height===0)continue;\n" +
        "target.__lumDone=1;window.__lumClicks++;clicked++;\n" +
        "try{target.scrollIntoView({block:'center'});}catch(x){}\n" +
        "var o={bubbles:true,cancelable:true,view:window,clientX:r.left+r.width/2,clientY:r.top+r.height/2};\n" +
        "try{target.dispatchEvent(new PointerEvent('pointerdown',o));}catch(x){}\n" +
        "try{target.dispatchEvent(new MouseEvent('mousedown',o));}catch(x){}\n" +
        "try{target.dispatchEvent(new PointerEvent('pointerup',o));}catch(x){}\n" +
        "try{target.dispatchEvent(new MouseEvent('mouseup',o));}catch(x){}\n" +
        "try{target.click();}catch(x){}\n" +
        "break;}}\n" +
        "var dom='';\n" +
        "if(head){var isRes=function(el){var hs=el.querySelectorAll('h3,[role=heading][aria-level=\"3\"]');for(var q=0;q<hs.length;q++){if(!re.test(hs[q].textContent||''))return true;}return false;};\n" +
        "var cc=head,best=null;for(var k=0;k<14&&cc.parentElement;k++){var p=cc.parentElement;if(isRes(p)||(p.innerText||'').length>12000)break;cc=p;if((cc.innerText||'').length>250)best=cc;}\n" +
        "if(best)dom=best.innerText||'';}\n" +
        "var lines=(document.body.innerText||'').split('\\n');var start=-1;\n" +
        "for(var a=0;a<lines.length;a++){if(re.test(lines[a])){start=a;break;}}\n" +
        "if(start<0){for(var b=0;b<lines.length;b++){if(/AI Overview/i.test(lines[b])&&lines[b].length<40){start=b;break;}}}\n" +
        "var out=[];\n" +
        "if(start>=0){for(var n=start+1;n<lines.length&&n<start+400;n++){var l=lines[n].trim();if(!l)continue;\n" +
        "if(/^(AI responses may include mistakes|Generative AI is experimental|People also ask|Things to know|Top stories|Related searches|Discussions and forums|Videos|Short videos|Images|Dive deeper in AI Mode|Ask anything|Web results|All results)/i.test(l))break;\n" +
        "if(/^https?:\\/\\//i.test(l)||/ › /.test(l)||titles[l])break;out.push(l);}}\n" +
        "var near=start>=0?lines.slice(start,start+80).join('\\n'):(document.body.innerText||'').slice(0,1500);\n" +
        "return JSON.stringify({txt:out.join('\\n'),dom:dom,found:start>=0||!!head,clicked:clicked,near:near.slice(0,4000),url:location.href});\n" +
        "}catch(e){return JSON.stringify({txt:'',dom:'',found:false,clicked:0,near:'error: '+e,url:location.href});}})()\n";

    private WebView web;
    private TextToSpeech tts;
    private boolean ttsReady = false;
    private boolean wantRead = false;
    private boolean readDone = false;
    private boolean speaking = false;
    private String pendingText = null;
    private String overviewText = null;
    private int polls = 0;
    private String lastPolled = "";
    private int stableCount = 0;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private TextView readBtn;
    private String verseTitle = "";
    private String lastNear = "";
    private String lastUrl = "";

    private int dp(float v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics()));
    }

    @SuppressLint("SetJavaScriptEnabled")
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        EdgeToEdge.enable(this);
        super.onCreate(savedInstanceState);

        String url = getIntent().getStringExtra(EXTRA_URL);
        String title = getIntent().getStringExtra(EXTRA_TITLE);
        String theme = getIntent().getStringExtra(EXTRA_THEME);
        if (url == null || !(url.startsWith("https://") || url.startsWith("http://"))) {
            finish();
            return;
        }

        boolean light = "light".equals(theme) || "sepia".equals(theme);
        int barBg = Color.parseColor("sepia".equals(theme) ? "#efe3ca" : ("light".equals(theme) ? "#ffffff" : "#111827"));
        int barText = Color.parseColor(light ? "#2c2117" : "#f1f5f9");
        int accent = Color.parseColor(light ? "#0f766e" : "#2dd4bf");

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(barBg);

        // Title bar: title + Close
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(16), dp(8), dp(8), dp(8));
        bar.setBackgroundColor(barBg);

        TextView tv = new TextView(this);
        tv.setText(TextUtils.isEmpty(title) ? "Search" : title);
        tv.setTextColor(barText);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        tv.setTypeface(Typeface.DEFAULT_BOLD);
        tv.setSingleLine(true);
        tv.setEllipsize(TextUtils.TruncateAt.END);
        bar.addView(tv, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        readBtn = new TextView(this);
        readBtn.setText("\u25B6 Read");
        readBtn.setTextColor(accent);
        readBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        readBtn.setTypeface(Typeface.DEFAULT_BOLD);
        readBtn.setPadding(dp(12), dp(10), dp(12), dp(10));
        readBtn.setContentDescription("Read the AI Overview aloud");
        readBtn.setOnClickListener(v -> {
            if (speaking) stopSpeaking();
            else readNow();
        });
        readBtn.setOnLongClickListener(v -> { copyDiagnostics(); return true; });
        bar.addView(readBtn);

        TextView close = new TextView(this);
        close.setText("Close");
        close.setTextColor(accent);
        close.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        close.setTypeface(Typeface.DEFAULT_BOLD);
        close.setPadding(dp(14), dp(10), dp(14), dp(10));
        close.setContentDescription("Close and return to Lumina");
        close.setOnClickListener(v -> finish());
        bar.addView(close);
        root.addView(bar, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        ProgressBar progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progress.setMax(100);
        progress.setIndeterminate(false);
        root.addView(progress, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(3)));

        FrameLayout holder = new FrameLayout(this);
        web = new WebView(this);
        holder.addView(web, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        root.addView(holder, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        setContentView(root);

        ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout());
            Insets ime = insets.getInsets(WindowInsetsCompat.Type.ime());
            v.setPadding(bars.left, bars.top, bars.right, Math.max(bars.bottom, ime.bottom));
            return WindowInsetsCompat.CONSUMED;
        });
        WindowInsetsControllerCompat c = WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView());
        c.setAppearanceLightStatusBars(light);
        c.setAppearanceLightNavigationBars(light);

        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setLoadWithOverviewMode(true);
        s.setUseWideViewPort(true);
        s.setSupportZoom(true);
        s.setBuiltInZoomControls(true);
        s.setDisplayZoomControls(false);
        String ua = s.getUserAgentString();
        if (ua != null) s.setUserAgentString(ua.replace("; wv", "").replaceAll("Version/\\d+(\\.\\d+)* ", ""));
        CookieManager.getInstance().setAcceptCookie(true);

        verseTitle = TextUtils.isEmpty(title) ? "" : title;
        wantRead = getIntent().getBooleanExtra(EXTRA_READ, false);
        readBtn.setVisibility(wantRead ? View.VISIBLE : View.GONE);
        if (wantRead) setupTts(getIntent().getStringExtra(EXTRA_VOICE),
                getIntent().getFloatExtra(EXTRA_RATE, 1f), getIntent().getFloatExtra(EXTRA_PITCH, 1f));
        CookieManager.getInstance().setAcceptThirdPartyCookies(web, true);

        web.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageFinished(WebView view, String pageUrl) {
                Uri u = Uri.parse(pageUrl);
                boolean results = u.getHost() != null && u.getHost().contains("google.") && "/search".equals(u.getPath());
                if (wantRead && !readDone && results) {
                    polls = 0; stableCount = 0; lastPolled = "";
                    handler.removeCallbacksAndMessages(null);
                    handler.postDelayed(WebPageActivity.this::pollOverview, 1200);
                }
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                Uri u = request.getUrl();
                String scheme = u.getScheme();
                if ("http".equals(scheme) || "https".equals(scheme)) return false;   // stay in the app
                try {
                    // intent:, market:, mailto: etc. go to the right app
                    Intent i = "intent".equals(scheme)
                            ? Intent.parseUri(u.toString(), Intent.URI_INTENT_SCHEME)
                            : new Intent(Intent.ACTION_VIEW, u);
                    i.addCategory(Intent.CATEGORY_BROWSABLE);
                    i.setComponent(null);
                    startActivity(i);
                } catch (Exception ignored) { }
                return true;
            }
        });
        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onProgressChanged(WebView view, int newProgress) {
                progress.setProgress(newProgress);
                progress.setVisibility(newProgress >= 100 ? View.INVISIBLE : View.VISIBLE);
            }
        });

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (web.canGoBack()) web.goBack();
                else finish();
            }
        });

        if (savedInstanceState != null) web.restoreState(savedInstanceState);
        else web.loadUrl(url);
    }

    /* ---------------- AI Overview: find, wait until it has finished appearing, then read ---------------- */

    private interface OverviewCallback { void done(String text, boolean found, int clicked); }

    private void findOverview(OverviewCallback cb) {
        if (web == null) return;
        web.evaluateJavascript(FIND_OVERVIEW_JS, value -> {
            String txt = "", dom = "";
            boolean found = false;
            int clicked = 0;
            try {
                String json = new JSONArray("[" + value + "]").getString(0);
                org.json.JSONObject o = new org.json.JSONObject(json);
                txt = cleanOverview(o.optString("txt"));
                dom = cleanOverview(o.optString("dom"));
                found = o.optBoolean("found");
                clicked = o.optInt("clicked");
                lastNear = o.optString("near");
                lastUrl = o.optString("url");
            } catch (Exception ignored) { }
            // Prefer the text-reading method; fall back to the page-structure method
            String best = txt.length() >= 120 ? txt : (dom.length() >= 120 ? dom : (txt.length() >= dom.length() ? txt : dom));
            cb.done(best, found, clicked);
        });
    }

    private void pollOverview() {
        if (web == null || readDone) return;
        findOverview((text, found, clicked) -> {
            polls++;
            if (clicked > 0) stableCount = 0;                      // just expanded: wait for the extra text
            else if (text.length() > 120 && text.equals(lastPolled)) stableCount++;
            else stableCount = 0;
            lastPolled = text;
            if (text.length() > 120 && stableCount >= 2) {          // unchanged for ~2 seconds: finished
                readDone = true;
                overviewText = text;
                speak(text);
            } else if (polls < 30) {
                handler.postDelayed(this::pollOverview, 1000);
            } else {
                readDone = true;
                if (text.length() > 60) { overviewText = text; speak(text); }
                else notFoundMessage(found);
            }
        });
    }

    // Read button when nothing has been read yet: try straight away and say what happened
    private void readNow() {
        findOverview((text, found, clicked) -> {
            if (clicked > 0) {
                // a "Show more" was just tapped: give the extra text a moment, then read everything
                handler.postDelayed(this::readNow, 1500);
                return;
            }
            if (text.length() < 60 && overviewText != null) text = overviewText;
            if (text.length() > 60) {
                readDone = true;
                overviewText = text;
                speak(text);
            } else {
                notFoundMessage(found);
                readDone = false; polls = 0; stableCount = 0; lastPolled = "";
                handler.removeCallbacksAndMessages(null);
                handler.postDelayed(this::pollOverview, 1000);
            }
        });
    }

    private void notFoundMessage(boolean found) {
        Toast.makeText(this, found
                ? "Found the AI Overview but couldn't read its text. Long-press Read to copy details for Claude."
                : "No AI Overview found on this page yet. Long-press Read to copy details for Claude.",
                Toast.LENGTH_LONG).show();
    }

    // Long-press Read: copy what the app sees, so it can be pasted into a chat for fixing
    private void copyDiagnostics() {
        findOverview((text, found, clicked) -> {
            String info = "Lumina AI Overview check\nURL: " + lastUrl + "\nFound heading: " + found
                    + "\nText chosen (" + text.length() + " chars):\n" + text
                    + "\n\n--- Page text near heading ---\n" + lastNear;
            android.content.ClipboardManager cm = (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            if (cm != null) cm.setPrimaryClip(android.content.ClipData.newPlainText("Lumina details", info));
            Toast.makeText(this, "Details copied. Paste them into your chat with Claude.", Toast.LENGTH_LONG).show();
        });
    }

    // Drop labels, buttons, source names and disclaimers; keep the actual explanation
    private static String cleanOverview(String raw) {
        if (raw == null) return "";
        StringBuilder out = new StringBuilder();
        for (String line : raw.split("\\n")) {
            String t = line.trim();
            if (t.isEmpty()) continue;
            if (t.matches("(?i)^(AI Overview|AI Mode|Show (more|all|less)|More|Learn more|Listen|Feedback|Thank you|Dive deeper.*)$")) continue;
            if (t.matches("(?i).*(AI responses may include mistakes|Generative AI is experimental|can make mistakes).*")) continue;
            if (t.matches("^\\+\\s?\\d+$")) continue;                      // "+3" source counters
            if (t.matches("^[\\w.-]+\\.(com|org|net|uk|io|info|edu)(/.*)?$")) continue; // bare site names
            if (t.split("\\s+").length < 3 && !t.endsWith(":")) continue;      // stray labels
            if (out.length() > 0) out.append("\n");
            out.append(t);
        }
        return out.toString().trim();
    }

    private void setupTts(String voiceName, float rate, float pitch) {
        tts = new TextToSpeech(this, status -> {
            if (status != TextToSpeech.SUCCESS) return;
            tts.setLanguage(Locale.UK);
            if (!TextUtils.isEmpty(voiceName)) {
                try {
                    Set<Voice> vs = tts.getVoices();
                    if (vs != null) for (Voice v : vs) if (v.getName().equals(voiceName)) { tts.setVoice(v); break; }
                } catch (Exception ignored) { }
            }
            tts.setSpeechRate(rate > 0 ? rate : 1f);
            tts.setPitch(pitch > 0 ? pitch : 1f);
            tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                @Override public void onStart(String id) { }
                @Override public void onDone(String id) { if (id.startsWith("last")) runOnUiThread(() -> setSpeaking(false)); }
                @Override public void onError(String id) { if (id.startsWith("last")) runOnUiThread(() -> setSpeaking(false)); }
                @Override public void onStop(String id, boolean interrupted) { }
            });
            ttsReady = true;
            if (pendingText != null) { String t = pendingText; pendingText = null; speak(t); }
        });
    }

    private void speak(String text) {
        if (tts == null) return;
        if (!ttsReady) { pendingText = text; return; }
        tts.stop();
        List<String> parts = new ArrayList<>();
        String intro = TextUtils.isEmpty(verseTitle) ? "AI Overview." : "AI Overview. " + verseTitle.replaceFirst("^Meaning of ", "") + ".";
        parts.add(intro);
        StringBuilder buf = new StringBuilder();
        for (String sentence : text.split("(?<=[.!?:;])\\s+|\\n")) {
            if (buf.length() + sentence.length() > 1500 && buf.length() > 0) { parts.add(buf.toString()); buf.setLength(0); }
            buf.append(sentence).append(' ');
        }
        if (buf.length() > 0) parts.add(buf.toString());
        for (int i = 0; i < parts.size(); i++) {
            String id = (i == parts.size() - 1 ? "last" : "p") + i;
            tts.speak(parts.get(i), TextToSpeech.QUEUE_ADD, null, id);
        }
        setSpeaking(true);
    }

    private void stopSpeaking() {
        if (tts != null) tts.stop();
        setSpeaking(false);
    }

    private void setSpeaking(boolean on) {
        speaking = on;
        if (readBtn != null) readBtn.setText(on ? "\u25A0 Stop" : "\u25B6 Read");
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        if (web != null) web.saveState(outState);
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        if (tts != null) { tts.stop(); tts.shutdown(); tts = null; }
        if (web != null) {
            web.stopLoading();
            web.destroy();
            web = null;
        }
        super.onDestroy();
    }
}
