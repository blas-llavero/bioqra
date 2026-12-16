package com.blasllavero.bioqra;

import android.app.Activity;
import android.app.AlertDialog;
import android.os.Bundle;
import android.os.Build;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.widget.Button;
import android.widget.EditText;
import android.widget.Spinner;
import android.widget.ArrayAdapter;
import java.util.Locale;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.text.Editable;
import android.text.TextWatcher;
import android.content.Intent;
import android.net.Uri;

import org.json.JSONArray;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.ExecutorService;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class MainActivity extends Activity {
    private static final int PICK_LOCAL_PDF = 8802;

    private void chooseLocalPdf() {
        Intent picker = new Intent(Intent.ACTION_OPEN_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE)
                .setType("application/pdf")
                .putExtra(Intent.EXTRA_LOCAL_ONLY, true)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try {
            startActivityForResult(picker, PICK_LOCAL_PDF);
        } catch (android.content.ActivityNotFoundException missing) {
            new AlertDialog.Builder(this).setMessage(LocalPdfPreview.label(this,
                    "No hi ha cap selector de fitxers.", "No hay un selector de archivos.",
                    "No file picker is available.")).setPositiveButton(android.R.string.ok, null).show();
        }
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != PICK_LOCAL_PDF || resultCode != RESULT_OK || data == null) return;
        LocalPdfPreview.show(this, data.getData());
    }
    private static final int BLUE = Color.rgb(24, 72, 91);
    private static final int GREEN = Color.rgb(18, 121, 94);
    private static final String INDEX = "https://rosalind.info/problems/list-view/";
    private static final String[] TRACKS = {"", "python-village", "bioinformatics-armory",
            "bioinformatics-textbook-track", "algorithmic-heights"};
    private static final Pattern LINK = Pattern.compile(
            "<a\\b[^>]*href=[\\\"'](/problems/([a-z0-9]+)/?)[\\\"'][^>]*>(.*?)</a>",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor();

    private final List<Challenge> challenges = new ArrayList<>();
    private LinearLayout root, list;
    private ScrollView mainScroll;
    private TextView status, heading;
    private ChatGptConnection chatGptConnection;
    private AiPreferences aiPreferences;
    private final List<ChatGptConnection.Model> aiModels=new ArrayList<>();
    private boolean loadingModels=false;
    private boolean automaticStartAttempted=false;
    private String challengeMode = "automatic";
    private String renderedLanguage="";
    private Button manualModeButton, automaticModeButton;
    private EditText search;
    private Spinner sourcePicker, availabilityPicker;
    private int currentPage = 0;
    private final List<ResearchCatalog.Item> researchItems = new ArrayList<>();
    private String section = "Challenges";

    private static class Challenge {
        final String id, title, url;
        Challenge(String id, String title, String url) {
            this.id = id; this.title = title; this.url = url;
        }
    }

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setStatusBarColor(BLUE);
        getWindow().setNavigationBarColor(Color.BLACK);
        chatGptConnection = new ChatGptConnection(this);
        aiPreferences = new AiPreferences(this);
        // Automatic is the initial mode. An explicit choice of Manual is
        // preserved across launches; AI requests still require signed-in
        // ChatGPT authorization and the existing local usage limits.
        challengeMode = getSharedPreferences("bioqra_mode", MODE_PRIVATE)
                .getString("mode","automatic");
        seed();
        researchItems.addAll(ResearchCatalog.initial());
        mergeGrand(GrandChallengeDiscovery.load(this));
        loadCached();
        renderedLanguage=UiLanguage.language(this);
        buildUi();
        if("automatic".equals(challengeMode) && chatGptConnection.canUsePlan()
                && aiPreferences.autoConsent() && !ProcessingControl.stopped()
                && !ProcessingControl.paused())startAutomaticQueue();
        refresh();
        refreshGrand();
    }

    private void seed() {
        String[][] data = {
            {"dna", "Counting DNA Nucleotides"},
            {"rna", "Transcribing DNA into RNA"},
            {"revc", "Complementing a Strand of DNA"},
            {"gc", "Computing GC Content"},
            {"hamm", "Counting Point Mutations"},
            {"subs", "Finding a Motif in DNA"}
        };
        for (String[] item : data) challenges.add(new Challenge(item[0], item[1],
                "https://rosalind.info/problems/" + item[0] + "/"));
    }

    private void loadCached() {
        try {
            byte[] bytes = new byte[1024 * 1024];
            int size;
            try (InputStream input = openFileInput("rosalind.json")) {
                ByteArrayOutputStream output = new ByteArrayOutputStream();
                byte[] buffer = new byte[8192];
                while ((size = input.read(buffer)) != -1) output.write(buffer, 0, size);
                size = output.size();
                if (size > bytes.length) return;
                bytes = output.toByteArray();
            }
            JSONArray arr = new JSONArray(new String(bytes, StandardCharsets.UTF_8));
            if (arr.length() < 50) return;
            List<Challenge> cached = new ArrayList<>();
            for (int i=0; i<arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                cached.add(new Challenge(o.getString("id"), o.getString("title"), o.getString("url")));
            }
            challenges.clear();
            challenges.addAll(cached);
        } catch (Exception ignored) { /* use bundled starter catalog */ }
    }

    private GradientDrawable bg(int color) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(12));
        return d;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private TextView text(String value, int size, boolean bold) {
        TextView t = new TextView(this);
        t.setText(UiLanguage.tr(this,value)); t.setTextSize(size); t.setTextColor(BLUE);
        if (bold) t.setTypeface(null, Typeface.BOLD);
        return t;
    }

    private Button button(String value) {
        Button b = new Button(this);
        b.setText(UiLanguage.tr(this,value));
        b.setAllCaps(false);
        b.setTextColor(Color.WHITE);
        b.setBackground(bg(GREEN));
        b.setPadding(dp(8), dp(10), dp(8), dp(10));
        return b;
    }

    // Configuration changes only: never put search text into saved state or preferences.
    private static final class BrowseState {
        final String query;
        final int source, availability, page;
        BrowseState(String query, int source, int availability, int page) {
            this.query=query; this.source=source; this.availability=availability; this.page=page;
        }
    }

    @Override public Object onRetainNonConfigurationInstance() {
        if (!"Challenges".equals(section) || search == null || sourcePicker == null
                || availabilityPicker == null) return null;
        return new BrowseState(search.getText().toString(), sourcePicker.getSelectedItemPosition(),
                availabilityPicker.getSelectedItemPosition(), currentPage);
    }

    private void buildUi() {
        Object previous = getLastNonConfigurationInstance();
        BrowseState browsing = previous instanceof BrowseState ? (BrowseState) previous : null;
        if (browsing != null) currentPage = browsing.page;
        ScrollView scroll = new ScrollView(this);
        mainScroll = scroll;
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(Color.rgb(248, 251, 250));
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), dp(16), dp(16), dp(20));
        // Android system bars never overlap app controls.
        scroll.setOnApplyWindowInsetsListener((view, insets) -> {
            android.graphics.Insets bars;
            if (Build.VERSION.SDK_INT >= 30) {
                bars = insets.getInsets(WindowInsets.Type.systemBars());
                root.setPadding(dp(16), dp(16) + bars.top, dp(16), dp(20) + bars.bottom);
            }
            return insets;
        });
        scroll.addView(root);
        setContentView(scroll);
        TextView title = text("BIOQRA", 30, true);
        title.setGravity(Gravity.CENTER_HORIZONTAL);
        root.addView(title,new LinearLayout.LayoutParams(-1,dp(58)));
        // The project subtitle belongs immediately below the app name,
        // not below the settings button.
        TextView subtitle = text("Automatic Open Bioinformatics Research & Patient Assistance", 13, false);
        subtitle.setGravity(Gravity.CENTER_HORIZONTAL);
        subtitle.setPadding(0,0,0,dp(12));
        root.addView(subtitle,new LinearLayout.LayoutParams(-1,-2));
        Button aiSettingsButton=button("⚙ AI Settings · models & automation");
        root.addView(aiSettingsButton,new LinearLayout.LayoutParams(-1,dp(49)));
        aiSettingsButton.setOnClickListener(v->startActivity(new Intent(this,AiSettingsActivity.class)));
        Button localPdfButton = button(LocalPdfPreview.label(this, "Obre un PDF local",
                "Abre un PDF local", "Open a local PDF"));
        root.addView(localPdfButton, new LinearLayout.LayoutParams(-1, dp(49)));
        localPdfButton.setOnClickListener(v -> chooseLocalPdf());
        status = text("Loading verified public challenges...", 13, false);
        status.setPadding(0, dp(12), 0, dp(12));
        root.addView(status);
        search = new EditText(this);
        search.setSingleLine(true);
        search.setHint(UiLanguage.tr(this,"Search challenges..."));
        search.setTextSize(16);
        root.addView(search);
        if (browsing != null) search.setText(browsing.query);
        search.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            public void onTextChanged(CharSequence s, int start, int before, int count) { currentPage = 0; showItems(); }
            public void afterTextChanged(Editable s) {}
        });
        sourcePicker = new Spinner(this);
        String[] displaySources=new String[ResearchCatalog.FILTERS.length];
        for(int i=0;i<displaySources.length;i++)
            displaySources[i]=UiLanguage.tr(this,ResearchCatalog.FILTERS[i]);
        ArrayAdapter<String> adapter = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item,
                displaySources);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        sourcePicker.setAdapter(adapter);
        sourcePicker.setContentDescription(UiLanguage.tr(this,"Filter bioinformatics challenges by source"));
        root.addView(sourcePicker, new LinearLayout.LayoutParams(-1, dp(52)));
        if (browsing != null && browsing.source >= 0 && browsing.source < displaySources.length)
            sourcePicker.setSelection(browsing.source);
        sourcePicker.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener() {
            private int lastPosition = sourcePicker.getSelectedItemPosition();
            @Override public void onItemSelected(android.widget.AdapterView<?> parent, View view,
                    int position, long id) {
                if (position == lastPosition) return;
                lastPosition = position;
                currentPage = 0;
                showItems();
            }
            @Override public void onNothingSelected(android.widget.AdapterView<?> parent) {}
        });
        availabilityPicker = new Spinner(this);
        String[] displayAvailability=new String[ResearchCatalog.AVAILABILITY_FILTERS.length];
        for(int i=0;i<displayAvailability.length;i++)
            displayAvailability[i]=UiLanguage.tr(this,ResearchCatalog.AVAILABILITY_FILTERS[i]);
        ArrayAdapter<String> availabilityAdapter = new ArrayAdapter<>(this,
                android.R.layout.simple_spinner_item, displayAvailability);
        availabilityAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        availabilityPicker.setAdapter(availabilityAdapter);
        // Load the entire catalog on every app launch. Other categories remain
        // available as optional filters; there is no default OPEN-only restriction.
        availabilityPicker.setSelection(ResearchCatalog.AVAILABILITY_FILTERS.length-1);
        availabilityPicker.setContentDescription(UiLanguage.tr(this,"Filter by competition availability"));
        root.addView(availabilityPicker, new LinearLayout.LayoutParams(-1, dp(52)));
        if (browsing != null && browsing.availability >= 0 && browsing.availability < displayAvailability.length)
            availabilityPicker.setSelection(browsing.availability);
        availabilityPicker.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener() {
            private int lastPosition = availabilityPicker.getSelectedItemPosition();
            @Override public void onItemSelected(android.widget.AdapterView<?> parent, View view,
                    int position, long id) {
                if (position == lastPosition) return;
                lastPosition = position;
                currentPage = 0;
                showItems();
            }
            @Override public void onNothingSelected(android.widget.AdapterView<?> parent) {}
        });
        row("Manual Mode", "Automatic Mode",
                () -> setChallengeMode("manual"),
                () -> setChallengeMode("automatic"));
        updateModeControls();
        LinearLayout controls=new LinearLayout(this);
        controls.setOrientation(LinearLayout.HORIZONTAL);
        for(String action:new String[]{"Pause processing","Stop processing","Resume processing"}){
            Button control=button(UiLanguage.tr(this,action));
            control.setAllCaps(false);
            LinearLayout.LayoutParams spacing=new LinearLayout.LayoutParams(0,dp(58),1);
            spacing.setMargins(dp(5),dp(5),dp(5),dp(5));
            controls.addView(control,spacing);
            control.setTag(action);
            ProcessingControl.styleButton(control,action);
            control.setOnClickListener(v->{
                if("Pause processing".equals(action))ProcessingControl.pause();
                else if("Stop processing".equals(action)){
                    ProcessingControl.stop();
                }else{
                    ProcessingControl.resume();
                    if("automatic".equals(challengeMode)
                            && !AutomaticChallengeRunner.running()){
                        showItems();
                        startAutomaticQueue();
                    }
                }
                for(int i=0;i<controls.getChildCount();i++){
                    Button item=(Button)controls.getChildAt(i);
                    ProcessingControl.styleButton(item,(String)item.getTag());
                }
                status.setText(UiLanguage.tr(this,ProcessingControl.label()));
            });
        }
        root.addView(controls);
        row("Cancer Research", "Refresh", () -> showSection("Cancer Research"), () -> {
            refresh();
            refreshGrand();
        });
        row("Challenges", "Hackathons", () -> showSection("Challenges"),
                () -> showSection("Hackathons"));
        row("App Description", "How to Use",
                this::playApprovedIntroduction,
                () -> showVideoNotice("How to Use"));
        heading = text("Challenges", 22, true);
        heading.setPadding(0, dp(14), 0, dp(10));
        root.addView(heading);
        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        root.addView(list);
        row("Home", "Help", () -> showSection("Challenges"), () -> showSection("Help"));
        showItems();
        refreshAiModels();
    }

    private void row(String left, String right, Runnable first, Runnable second) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setPadding(0, dp(12), 0, dp(4));
        Button a = button(left); Button b = button(right);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, dp(56), 1);
        p.setMargins(0, 0, dp(6), 0);
        r.addView(a, p);
        LinearLayout.LayoutParams q = new LinearLayout.LayoutParams(0, dp(56), 1);
        q.setMargins(dp(6), 0, 0, 0);
        r.addView(b, q);
        a.setOnClickListener(v -> first.run()); b.setOnClickListener(v -> second.run());
        if("Manual Mode".equals(left) && "Automatic Mode".equals(right)) {
            manualModeButton=a; automaticModeButton=b;
            a.setAlpha("manual".equals(challengeMode)?1f:0.56f);
            b.setAlpha("automatic".equals(challengeMode)?1f:0.56f);
        }
        root.addView(r);
    }

    private final android.os.Handler uiRefresh=
            new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable pollAutomation=new Runnable(){
        @Override public void run(){
            if(isFinishing()||isDestroyed())return;
            if(list!=null && "automatic".equals(challengeMode)){
                showItems();
                if(!chatGptConnection.canUsePlan()||!aiPreferences.autoConsent()){
                    // Never display old queue progress as active when authorization
                    // has been removed; never start an unauthenticated queue.
                    if(AutomaticChallengeRunner.running())ProcessingControl.stop();
                    status.setText(UiLanguage.tr(MainActivity.this,
                            "Automatic Mode selected. Connect ChatGPT in Settings to start."));
                }else{
                    String message=AutomaticChallengeRunner.status();
                    if(message!=null&&!message.isEmpty())
                        status.setText(UiLanguage.tr(MainActivity.this,message));
                }
            }
            uiRefresh.postDelayed(this,1500);
        }
    };

    @Override protected void onPause(){
        uiRefresh.removeCallbacks(pollAutomation);
        super.onPause();
    }

    @Override protected void onResume() {
        super.onResume();
        if(!renderedLanguage.isEmpty() && !renderedLanguage.equals(UiLanguage.language(this))){
            // Rebuild static labels after returning from language selection.
            renderedLanguage=UiLanguage.language(this);
            recreate();
            return;
        }
        uiRefresh.removeCallbacks(pollAutomation);
        uiRefresh.postDelayed(pollAutomation,500);
        if(list!=null){
            challengeMode=getSharedPreferences("bioqra_mode",MODE_PRIVATE)
                    .getString("mode","automatic");
            updateModeControls();
            if(!chatGptConnection.canUsePlan())aiModels.clear();
            showItems();
            refreshAiModels();
            if("automatic".equals(challengeMode)){
                if(!chatGptConnection.canUsePlan()||!aiPreferences.autoConsent()){
                    if(AutomaticChallengeRunner.running())ProcessingControl.stop();
                    automaticStartAttempted=false;
                    status.setText(UiLanguage.tr(this,
                            "Automatic Mode selected. Connect ChatGPT in Settings to start."));
                }else if(!ProcessingControl.paused() && !ProcessingControl.stopped()
                        && !automaticStartAttempted){
                    // After the authorized sign-in, process the research queue
                    // serially. Selecting the mode alone cannot start research.
                    startAutomaticQueue();
                }
            }
        }
    }

    private void setChallengeMode(String next) {
        challengeMode = "automatic".equals(next) ? "automatic" : "manual";
        getSharedPreferences("bioqra_mode",MODE_PRIVATE).edit()
                .putString("mode",challengeMode).apply();
        updateModeControls();
        if("automatic".equals(challengeMode)){
            automaticStartAttempted=false;
            if(!chatGptConnection.canUsePlan()||!aiPreferences.autoConsent()){
                // Choosing Automatic Mode opens configuration first. Do not
                // retrieve or process any challenge before authorized sign-in.
                status.setText(UiLanguage.tr(this,
                        "Automatic Mode selected. Connect ChatGPT in Settings to start."));
                startActivity(new Intent(this,AiSettingsActivity.class));
                return;
            }
            ProcessingControl.resume();
            showItems();
            startAutomaticQueue();
        }else{
            ProcessingControl.stop();
            automaticStartAttempted=false;
        }
    }

    /** Process the currently filtered challenge list without launching a detail screen. */
    private void startAutomaticQueue(){
        if(!"automatic".equals(challengeMode)
                ||!chatGptConnection.canUsePlan()||!aiPreferences.autoConsent()
                ||ProcessingControl.paused()||ProcessingControl.stopped())return;
        if(AutomaticChallengeRunner.running())return;
        if(!"Challenges".equals(section))showSection("Challenges");
        List<AutomaticChallengeRunner.Item> tasks=new ArrayList<>();
        for(ResultRow row:displayedRows){
            if(!TrustedChallengeReader.approved(row.url))continue;
            tasks.add(new AutomaticChallengeRunner.Item(row.title,row.url,row.kind));
        }
        if(tasks.isEmpty()){
            status.setText("No eligible challenges for the current filters.");
            return;
        }
        AutomaticChallengeRunner.start(this,tasks);
        automaticStartAttempted=true;
        status.setText(UiLanguage.tr(this,AutomaticChallengeRunner.status()));
    }

    private void updateModeControls() {
        if(manualModeButton!=null && automaticModeButton!=null){
            boolean manual="manual".equals(challengeMode);
            manualModeButton.setSelected(manual);
            automaticModeButton.setSelected(!manual);
            manualModeButton.setAlpha(manual?1f:0.75f);
            automaticModeButton.setAlpha(manual?0.75f:1f);
            manualModeButton.setBackground(bg(manual?GREEN:Color.rgb(125,125,125)));
            automaticModeButton.setBackground(bg(manual?Color.rgb(125,125,125):GREEN));
            manualModeButton.setContentDescription("Manual mode, no AI usage"+
                    ("manual".equals(challengeMode)?", selected":""));
            automaticModeButton.setContentDescription("Automatic mode, ChatGPT analysis"+
                    ("automatic".equals(challengeMode)?", selected":""));
        }
        // Use a short and readable confirmation in the existing status line.
        if(status!=null && status.getText().toString().startsWith("Mode:"))
            status.setText(UiLanguage.tr(this,"Mode: ")+("automatic".equals(challengeMode)
                    ? UiLanguage.tr(this,"Automatic — challenge processing starts from the main list") : UiLanguage.tr(this,"Manual — offline tools and no AI usage")));
    }

    private void refreshAiModels() {
        if(loadingModels || !chatGptConnection.canUsePlan())return;
        loadingModels=true;
        WORKER.execute(()->{
            try{
                List<ChatGptConnection.Model> models=chatGptConnection.models();
                runOnUiThread(()->{
                    loadingModels=false;
                    aiModels.clear();aiModels.addAll(models);
                    showItems();
                });
            }catch(Exception e){
                runOnUiThread(()->{loadingModels=false;});
            }
        });
    }

    private final List<ResultRow> displayedRows=new ArrayList<>();

    private void openChallenge(String title,String url,String kind){
        // Detail screens are for inspection. They never start or drive the queue.
        Intent intent=new Intent(this,ChallengeActivity.class);
        intent.putExtra(ChallengeActivity.TITLE,title);
        intent.putExtra(ChallengeActivity.URL,url);
        intent.putExtra(ChallengeActivity.KIND,kind);
        intent.putExtra(ChallengeActivity.MODE,"manual");
        intent.putExtra(ChallengeActivity.AUTO_QUEUE,false);
        startActivity(intent);
    }

    private void playApprovedIntroduction() {
        startActivity(new Intent(this, VideoActivity.class));
    }

    private void showVideoNotice(String videoType) {
        String description = videoType.equals("App Description")
                ? "This video will explain BIOQRA's mission: helping researchers explore and verify bioinformatics challenges, including cancer research, while making scientific knowledge more accessible."
                : "This video will demonstrate how to search challenges, refresh Rosalind data, open cancer research resources and navigate hackathon listings, using real screenshots from the application.";
        new AlertDialog.Builder(this)
                .setTitle(videoType + " — Video coming soon")
                .setMessage(description + "\n\nA narrated, captioned video of up to 30 seconds will be available after the project owner has reviewed and approved the media. No video is included in this build.")
                .setPositiveButton("OK", (dialog, which) -> dialog.dismiss())
                .show();
    }

    private void showSection(String sectionName) {
        section = sectionName;
        currentPage = 0;
        // Both the source filter and search apply throughout the research catalog.
        search.setVisibility("Challenges".equals(section) ? View.VISIBLE : View.GONE);
        sourcePicker.setVisibility("Challenges".equals(section) ? View.VISIBLE : View.GONE);
        availabilityPicker.setVisibility("Challenges".equals(section) ? View.VISIBLE : View.GONE);
        showItems();
    }

    private void addLink(int position, String title, String description, String url, String kind) {
        LinearLayout card=new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(bg(Color.WHITE));
        card.setPadding(dp(14),dp(10),dp(14),dp(10));
        LinearLayout.LayoutParams outer=new LinearLayout.LayoutParams(-1,-2);
        outer.setMargins(0,dp(4),0,dp(8));
        list.addView(card,outer);
        TextView t=text(title+"\n"+UiLanguage.tr(this,description),16,false);
        // Number only the translated display text, never the saved key or detail title.
        t.setText(position + ". " + t.getText());
        card.addView(t);
        t.setOnClickListener(v->openChallenge(title,url,kind));
        LinearLayout modelRow=new LinearLayout(this);
        modelRow.setOrientation(LinearLayout.HORIZONTAL);
        modelRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView label=text("AI model:",13,true);
        modelRow.addView(label,new LinearLayout.LayoutParams(dp(78),dp(48)));
        Spinner picker=new Spinner(this);
        List<String> names=new ArrayList<>();
        List<String> keys=new ArrayList<>();
        names.add(UiLanguage.tr(this,"Use global model"));keys.add(AiPreferences.AUTO);
        for(ChatGptConnection.Model model:aiModels){
            names.add(model.title);keys.add(model.slug);
        }
        ArrayAdapter<String> adapter=new ArrayAdapter<>(this,
                android.R.layout.simple_spinner_item,names);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        picker.setAdapter(adapter);
        String key=AiPreferences.stableKey(title,title);
        int stage=aiPreferences.processingStage(key);
        String[] stageLabels={"Processing pending","Challenge statement retrieved / in preparation",
                "Dataset search and analysis","AI proposal in preparation",
                "PDF and ZIP export pending","Processing completed"};
        TextView processing=text(UiLanguage.tr(this,stageLabels[Math.max(0,Math.min(5,stage))]),14,true);
        String outcome=aiPreferences.processingOutcome(key);
        if("source_error".equals(outcome)){
            processing.setText(UiLanguage.tr(this,"Official challenge statement unavailable"));
            processing.setTextColor(Color.rgb(160,48,48));
        }else if("processing_error".equals(outcome)){
            processing.setText(UiLanguage.tr(this,"Processing error"));
            processing.setTextColor(Color.rgb(160,48,48));
        }else if("attempt_pending".equals(outcome)){
            processing.setText(UiLanguage.tr(this,"AI attempt not completed; review required"));
            processing.setTextColor(Color.rgb(157,102,18));
        }else if("export_error".equals(outcome)){
            processing.setText(UiLanguage.tr(this,"PDF or ZIP export failed"));
            processing.setTextColor(Color.rgb(160,48,48));
        }else processing.setTextColor(stage==5?GREEN:BLUE);
        card.addView(processing,new LinearLayout.LayoutParams(-1,-2));
        if(stage==5 && !"export_error".equals(outcome)){
            String evidenceNote="";
            if("insufficient".equals(outcome)){
                // Older releases incorrectly labelled every unvalidated dataset
                // insufficient. Recheck local files without repeating an AI call.
                evidenceNote=ResearchEvidenceArchive.downloadedCount(this,key)>0
                        ?"Research data downloaded; scientific validation pending"
                        :"No real research data downloaded";
            }else if("no_research_data".equals(outcome)){
                evidenceNote="No real research data downloaded";
            }else if("data_unvalidated".equals(outcome)){
                evidenceNote="Research data downloaded; scientific validation pending";
            }
            if(!evidenceNote.isEmpty()){
                TextView note=text(UiLanguage.tr(this,evidenceNote),13,false);
                note.setTextColor(Color.rgb(157,102,18));
                card.addView(note,new LinearLayout.LayoutParams(-1,-2));
            }
        }
        String error=aiPreferences.processingError(key);
        if(!error.isEmpty() && stage<5){
            TextView notice=text(UiLanguage.tr(this,error),12,false);
            notice.setTextColor(Color.rgb(160,48,48));
            card.addView(notice,new LinearLayout.LayoutParams(-1,-2));
        }
        android.widget.ProgressBar progress=new android.widget.ProgressBar(
                this,null,android.R.attr.progressBarStyleHorizontal);
        progress.setMax(5);
        progress.setProgress(stage);
        card.addView(progress,new LinearLayout.LayoutParams(-1,dp(12)));
        String override=aiPreferences.override(key);
        if(override!=null && !keys.contains(override)){
            names.add("Unavailable saved model: "+override);
            keys.add(override);
            adapter.notifyDataSetChanged();
        }
        int selected=override==null?0:keys.indexOf(override);
        picker.setSelection(Math.max(0,selected));
        picker.setEnabled(!aiModels.isEmpty() && !aiPreferences.applyModelToAll());
        picker.setContentDescription("Select ChatGPT model for "+title);
        picker.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener(){
            @Override public void onItemSelected(android.widget.AdapterView<?> parent,
                    View view,int position,long id){
                if(position<0 || position>=keys.size())return;
                aiPreferences.setOverride(key,position==0?null:keys.get(position));
            }
            @Override public void onNothingSelected(android.widget.AdapterView<?> parent){}
        });
        modelRow.addView(picker,new LinearLayout.LayoutParams(0,dp(48),1));
        card.addView(modelRow);
        Button open=button("Open challenge");
        open.setContentDescription(open.getText() + " " + position + ": " + title);
        // Let long translations and large fonts expand the touch target.
        open.setSingleLine(false);
        open.setMinimumHeight(dp(48));
        card.addView(open,new LinearLayout.LayoutParams(-1,LinearLayout.LayoutParams.WRAP_CONTENT));
        open.setOnClickListener(v->openChallenge(title,url,kind));
    }

    private static class ResultRow {
        final String title, description, url, kind;
        ResultRow(String title, String description, String url, String kind) {
            this.title=title; this.description=description; this.url=url; this.kind=kind;
        }
    }

    private void addResearch(List<ResultRow> rows, ResearchCatalog.Item item) {
        rows.add(new ResultRow(item.title, item.source+" · "+UiLanguage.challengeLabel(this,item)
                +"\n"+UiLanguage.challengeSummary(this,item), item.url, item.kind));
    }

    private void addFilterResetIfNeeded() {
        if (!"Challenges".equals(section)) return;
        int allRecords = ResearchCatalog.AVAILABILITY_FILTERS.length - 1;
        if (search.length() == 0 && sourcePicker.getSelectedItemPosition() == 0
                && availabilityPicker.getSelectedItemPosition() == allRecords) return;

        Button reset = button("All records");
        reset.setOnClickListener(v -> {
            currentPage = 0;
            sourcePicker.setSelection(0);
            availabilityPicker.setSelection(allRecords);
            // The search watcher redraws the catalog, including spinner-only resets.
            search.setText("");
        });
        list.addView(reset);
    }

    private void displayPage(List<ResultRow> rows) {
        displayedRows.clear();displayedRows.addAll(rows);
        int total=rows.size();
        int pageCount=Math.max(1, (total + ResearchCatalog.PAGE_SIZE - 1)
                / ResearchCatalog.PAGE_SIZE);
        currentPage=Math.max(0,Math.min(currentPage,pageCount-1));
        if(total==0) {
            list.addView(text("No matching challenges. Change the filters or refresh.",15,false));
            addFilterResetIfNeeded();
            return;
        }
        int start=currentPage * ResearchCatalog.PAGE_SIZE;
        int end=Math.min(total,start + ResearchCatalog.PAGE_SIZE);
        String of=UiLanguage.tr(this," of ");
        TextView summary=text(UiLanguage.tr(this,"Showing ")+(start+1)+"–"+end+of+total+
                " · "+UiLanguage.tr(this,"Page")+" "+(currentPage+1)+of+pageCount,14,true);
        if (Build.VERSION.SDK_INT >= 28) summary.setAccessibilityHeading(true);
        summary.setPadding(0,dp(8),0,dp(12));
        list.addView(summary);
        if (pageCount > 2) {
            LinearLayout jumps = new LinearLayout(this);
            jumps.setOrientation(LinearLayout.HORIZONTAL);
            addPageJump(jumps, 0);
            addPageJump(jumps, pageCount - 1);
            list.addView(jumps);
        }
        for (int i=start; i<end; i++) {
            ResultRow row=rows.get(i);
            addLink(i + 1,row.title,row.description,row.url,row.kind);
        }
        LinearLayout nav=new LinearLayout(this);
        nav.setOrientation(LinearLayout.HORIZONTAL);
        nav.setPadding(0,dp(12),0,dp(12));
        Button prev=button("Previous");
        Button next=button("Next");
        prev.setEnabled(currentPage>0);
        next.setEnabled(currentPage+1<pageCount);
        prev.setAlpha(prev.isEnabled() ? 1f : 0.45f);
        next.setAlpha(next.isEnabled() ? 1f : 0.45f);
        LinearLayout.LayoutParams l=new LinearLayout.LayoutParams(0,dp(52),1);
        l.setMargins(0,0,dp(6),0);
        nav.addView(prev,l);
        LinearLayout.LayoutParams r=new LinearLayout.LayoutParams(0,dp(52),1);
        r.setMargins(dp(6),0,0,0);
        nav.addView(next,r);
        prev.setOnClickListener(v -> { currentPage--; showItems(); scrollToResults(); });
        next.setOnClickListener(v -> { currentPage++; showItems(); scrollToResults(); });
        list.addView(nav);
    }

    private void addPageJump(LinearLayout jumps, int target) {
        Button jump = button(UiLanguage.tr(this, "Page") + " " + (target + 1));
        jump.setEnabled(currentPage != target);
        jump.setAlpha(jump.isEnabled() ? 1f : 0.45f);
        jump.setOnClickListener(v -> {
            currentPage = target;
            showItems();
            scrollToResults();
        });
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1);
        params.setMargins(dp(4), 0, dp(4), dp(8));
        jumps.addView(jump, params);
    }

    private void scrollToResults() {
        if (mainScroll != null) {
            mainScroll.post(() -> mainScroll.smoothScrollTo(0, heading.getTop()));
        }
    }

    private void showItems() {
        if (list == null) return;
        list.removeAllViews();
        heading.setText(UiLanguage.tr(this,section));
        List<ResultRow> rows=new ArrayList<>();
        if (section.equals("Challenges")) {
            String query=CatalogSearch.key(search.getText().toString());
            int sourceIndex=sourcePicker.getSelectedItemPosition();
            String source=sourceIndex>=0 && sourceIndex<ResearchCatalog.FILTERS.length
                    ?ResearchCatalog.FILTERS[sourceIndex]:"All sources";
            int availabilityIndex=availabilityPicker.getSelectedItemPosition();
            String availability=availabilityIndex>=0
                    && availabilityIndex<ResearchCatalog.AVAILABILITY_FILTERS.length
                    ?ResearchCatalog.AVAILABILITY_FILTERS[availabilityIndex]:"Open / Upcoming";

            // Real competitions, research benchmarks and education are separated.
            if (availability.equals("Educational exercises") || availability.equals("All records")) {
                if (source.equals("All sources") || source.equals(ResearchCatalog.ROSALIND)) {
                    for (Challenge challenge:challenges) {
                        String haystack=CatalogSearch.key(challenge.title+" "+challenge.id+" Rosalind");
                        if(haystack.contains(query)) rows.add(new ResultRow(challenge.title,
                                "Rosalind · "+UiLanguage.tr(this,"Educational exercise")+" · "+challenge.id.toUpperCase(Locale.ROOT),
                                challenge.url, "educational"));
                    }
                }
            }
            for(ResearchCatalog.Item item:researchItems) {
                if(!source.equals("All sources") && !source.equals(item.source)) continue;
                String haystack=CatalogSearch.key(item.title+" "+item.source+" "+item.summary+" "+item.topic);
                if(!haystack.contains(query)) continue;
                String state=item.availability();
                boolean include=false;
                if(availability.equals("Open / Upcoming"))
                    include=state.equals("OPEN") || state.equals("UPCOMING");
                else if(availability.equals("Research benchmarks"))
                    include=state.equals("BENCHMARK");
                else if(availability.equals("Needs verification"))
                    include=state.equals("CHECK");
                else if(availability.equals("All records"))
                    include=true;
                if(include) addResearch(rows,item);
            }
            TextView context=text("All challenge records are shown by default, including educational, historical and unverified entries. Use the availability filter to narrow the list. Official registration and eligibility must be checked with the organizer.",13,false);
            context.setPadding(0,dp(8),0,dp(8));
            list.addView(context);
        } else if (section.equals("Cancer Research")) {
            list.addView(text("Priority: real cancer research opportunities. Projects already funded are hidden; use All records in Challenges to see historical projects. Confirm applications with each organizer.",15,false));
            for(ResearchCatalog.Item item:researchItems) {
                if(!item.topic.contains("cancer") && !ResearchCatalog.CANCER.equals(item.source)) continue;
                if(item.availability().equals("OPEN") || item.availability().equals("UPCOMING"))
                    addResearch(rows,item);
            }
        } else if (section.equals("Hackathons")) {
            list.addView(text("Showing confirmed open/upcoming opportunities only. Historical hackathons and unverified directories are available under Challenges → All records.",15,false));
            for(ResearchCatalog.Item item:researchItems) {
                if(!ResearchCatalog.HACK.equals(item.source) && !ResearchCatalog.ML.equals(item.source)) continue;
                if(item.availability().equals("OPEN") || item.availability().equals("UPCOMING"))
                    addResearch(rows,item);
            }
        } else {
            list.addView(text("BIOQRA is an experimental open-source research catalog, not a medical device. Challenge links open in your browser.\n\n"
                    +"The app checks Rosalind and Open Problems automatically. Competition availability is reviewed periodically and may change; always check registration with the official organizer.\n\n"
                    +"Conceived and programmed by Blas Llavero · blasllavero.com",16,false));
            return;
        }
        displayPage(rows);
    }

    private void mergeGrand(List<ResearchCatalog.Item> live) {
        if(live == null || live.isEmpty()) return;
        // The official live index supersedes curated Grand Challenge snapshots.
        // Keep all non-Grand sources unchanged and avoid duplicate challenge URLs.
        researchItems.removeIf(item -> ResearchCatalog.GRAND.equals(item.source));
        researchItems.addAll(live);
    }

    private void refreshGrand() {
        WORKER.execute(() -> {
            try {
                List<ResearchCatalog.Item> updated=GrandChallengeDiscovery.discover();
                GrandChallengeDiscovery.save(this,updated);
                runOnUiThread(() -> {
                    mergeGrand(updated);
                    status.setText("Official Grand Challenge index refreshed: "
                            + updated.size()+" accepting/upcoming entries · Rosalind and Open Problems available");
                    showItems();
                });
            } catch(Exception e) {
                runOnUiThread(() -> {
                    status.setText("Grand Challenge live search unavailable; saved list kept. "
                            + "Use Refresh to retry.");
                    showItems();
                });
            }
        });
    }

    private void refresh() {
        if (status == null) return;
        status.setText("Refreshing Rosalind and Open Problems...");
        WORKER.execute(() -> {
            try {
                Map<String, Challenge> all = new LinkedHashMap<>();
                for (String track : TRACKS) {
                    String url = INDEX + (track.isEmpty() ? "" : "?location=" + track);
                    HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
                    conn.setConnectTimeout(12000);
                    conn.setReadTimeout(15000);
                    conn.setInstanceFollowRedirects(false);
                    conn.setRequestProperty("User-Agent", "BIOQRA-Android/0.1");
                    if (conn.getResponseCode() != 200) throw new Exception("HTTP " + conn.getResponseCode());
                    ByteArrayOutputStream data = new ByteArrayOutputStream();
                    try (InputStream input = conn.getInputStream()) {
                        byte[] chunk = new byte[8192]; int n;
                        while ((n = input.read(chunk)) > -1) {
                            data.write(chunk, 0, n);
                            if (data.size() > 2_000_000) throw new Exception("Response too large");
                        }
                    } finally { conn.disconnect(); }
                    Matcher m = LINK.matcher(data.toString("UTF-8"));
                    int count = 0;
                    while (m.find()) {
                        String id = m.group(2).toLowerCase(java.util.Locale.ROOT);
                        String title = android.text.Html.fromHtml(m.group(3).replaceAll("<[^>]+>", " "),
                                android.text.Html.FROM_HTML_MODE_LEGACY).toString().trim().replaceAll("\\s+", " ");
                        if (title.length() < 4 || title.length() > 160) continue;
                        if (!all.containsKey(id)) all.put(id, new Challenge(id, title,
                                "https://rosalind.info/problems/" + id + "/"));
                        count++;
                    }
                    if (count == 0) throw new Exception("Unexpected official page format");
                }
                if (all.size() < 200) throw new Exception("Incomplete index: " + all.size());
                JSONArray array = new JSONArray();
                for (Challenge c : all.values()) {
                    JSONObject item = new JSONObject();
                    item.put("id", c.id); item.put("title", c.title); item.put("url", c.url);
                    array.put(item);
                }
                try (java.io.OutputStream output = openFileOutput("rosalind.json", MODE_PRIVATE)) {
                    output.write(array.toString().getBytes(StandardCharsets.UTF_8));
                }
                // Open Problems is checked independently. An unavailable official page
                // must not invalidate a successful Rosalind update.
                List<ResearchCatalog.Item> openUpdated = null;
                String openStatus = "Open Problems: reviewed catalog";
                try {
                    HttpURLConnection conn = (HttpURLConnection) new URL(
                            "https://openproblems.bio/benchmarks/").openConnection();
                    conn.setConnectTimeout(10000);
                    conn.setReadTimeout(15000);
                    conn.setInstanceFollowRedirects(false);
                    if (conn.getResponseCode()!=200) throw new Exception("HTTP "+conn.getResponseCode());
                    ByteArrayOutputStream data = new ByteArrayOutputStream();
                    try (InputStream input=conn.getInputStream()) {
                        byte[] buf=new byte[8192]; int n;
                        while ((n=input.read(buf))!=-1) {
                            data.write(buf,0,n);
                            if (data.size()>2_000_000) throw new Exception("Response too large");
                        }
                    } finally { conn.disconnect(); }
                    openUpdated=ResearchCatalog.parseOpenProblems(data.toString("UTF-8"));
                    openStatus="Open Problems: "+openUpdated.size()+" verified index links";
                } catch (Exception ignored) {
                    // Keep pre-reviewed entries; no unsupported real-time claims.
                }
                final List<ResearchCatalog.Item> updatedOpen = openUpdated;
                final String finalOpenStatus = openStatus;
                runOnUiThread(() -> {
                    challenges.clear();
                    challenges.addAll(all.values());
                    if (updatedOpen != null) {
                        researchItems.removeIf(item -> ResearchCatalog.OPEN.equals(item.source));
                        researchItems.addAll(updatedOpen);
                    }
                    status.setText(challenges.size() + " Rosalind challenges · " + finalOpenStatus);
                    showItems();
                });
            } catch (Exception e) {
                runOnUiThread(() -> status.setText(challenges.size() +
                        " saved challenges · refresh unavailable (" + e.getMessage() + ")"));
            }
        });
    }
}
