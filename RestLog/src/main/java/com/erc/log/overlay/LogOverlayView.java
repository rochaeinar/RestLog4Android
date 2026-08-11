package com.erc.log.overlay;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.text.Editable;
import android.text.Spannable;
import android.text.SpannableStringBuilder;
import android.text.TextWatcher;
import android.text.style.ForegroundColorSpan;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.erc.log.configuration.Level;
import com.erc.log.helpers.Preferences;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * The panel itself: a draggable, resizable console that renders the log buffer on top of
 * the running app. It owns no state that matters — {@link LogOverlayManager} keeps the
 * buffer, so this view can be thrown away and rebuilt on every activity change.
 * <p>
 * Two visual states: the full panel, and a collapsed bubble that only shows how many lines
 * are waiting. The close button collapses into the bubble instead of removing the panel —
 * on a device there is no console to type {@code enable()} again. A long press on the
 * bubble is what actually turns the panel off.
 */
class LogOverlayView extends LinearLayout {

    private static final float DEFAULT_WIDTH_RATIO = 0.92f;
    private static final float DEFAULT_HEIGHT_RATIO = 0.45f;
    private static final int MIN_WIDTH_DP = 180;
    private static final int MIN_HEIGHT_DP = 120;
    private static final int BUBBLE_DP = 52;

    private static final int COLOR_ERROR = Color.parseColor("#FF5252");
    private static final int COLOR_WARN = Color.parseColor("#FFD740");
    private static final int COLOR_INFO = Color.parseColor("#40C4FF");
    private static final int COLOR_DEBUG = Color.parseColor("#EEEEEE");
    private static final int COLOR_VERBOSE = Color.parseColor("#9E9E9E");

    private static final SimpleDateFormat TIME_FORMAT =
            new SimpleDateFormat("HH:mm:ss", Locale.US);

    private final LogOverlayManager manager;
    private final float density;
    private final int touchSlop;

    private LinearLayout header;
    private LinearLayout dragArea;
    private TextView title;
    private TextView filterButton;
    private TextView pauseButton;
    private TextView keepScreenButton;
    private TextView shareButton;
    private TextView downloadButton;
    private TextView clearButton;
    private TextView closeButton;
    private View separator;
    private LinearLayout clearConfirm;
    private LinearLayout downloadConfirm;
    private EditText filterInput;
    private ScrollView scrollView;
    private TextView console;
    private View resizeHandle;
    private TextView bubble;

    private LogOverlayIcons.Grip gripIcon;
    private LogOverlayIcons.ResizeArrow resizeIcon;

    /** Number of lines currently painted, shown in the header and on the bubble. */
    private int visibleCount;

    private LogOverlayConfig config = new LogOverlayConfig();
    private boolean collapsed;
    private float posX;
    private float posY;
    private int panelWidth;
    private int panelHeight;

    /** Geometry of the expanded panel, kept while collapsed so expanding restores it. */
    private float expandedX;
    private float expandedY;

    private float downRawX;
    private float downRawY;
    private boolean moved;
    private boolean longPressFired;

    LogOverlayView(Context context, LogOverlayManager manager) {
        super(context);
        this.manager = manager;
        this.density = getResources().getDisplayMetrics().density;
        this.touchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
        setOrientation(VERTICAL);
        setClipChildren(true);
        buildHeader();
        buildSeparator();
        buildClearConfirm();
        buildDownloadConfirm();
        buildFilterInput();
        buildConsole();
        buildResizeHandle();
        buildBubble();
    }

    // ------------------------------------------------------------------
    // Construction
    // ------------------------------------------------------------------

    private void buildHeader() {
        header = new LinearLayout(getContext());
        header.setOrientation(HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(6), dp(4), dp(6), dp(4));
        header.setLayoutParams(new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        // Grip + title form a single wide drag target, so the gesture is both discoverable
        // and comfortable to hit; the buttons keep their own taps.
        dragArea = new LinearLayout(getContext());
        dragArea.setOrientation(HORIZONTAL);
        dragArea.setGravity(Gravity.CENTER_VERTICAL);
        dragArea.setLayoutParams(new LayoutParams(0, LayoutParams.MATCH_PARENT, 1f));

        gripIcon = new LogOverlayIcons.Grip(LogOverlayIcons.COLOR_IDLE, dp(1) + 0.5f, dp(3));
        View grip = new View(getContext());
        grip.setBackground(gripIcon);
        LayoutParams gripParams = new LayoutParams(dp(14), dp(18));
        gripParams.setMargins(0, 0, dp(6), 0);
        grip.setLayoutParams(gripParams);
        dragArea.addView(grip);

        title = new TextView(getContext());
        title.setTextColor(Color.parseColor("#BBBBBB"));
        title.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        title.setText("RestLog");
        title.setLayoutParams(new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));
        dragArea.addView(title);

        header.addView(dragArea);

        filterButton = headerButton("FIND");
        pauseButton = headerButton("PAUSE");
        keepScreenButton = headerButton("SCR");
        shareButton = headerButton("SHARE");
        downloadButton = headerButton("DL");
        clearButton = headerButton("CLR");
        closeButton = headerButton("X");

        filterButton.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                toggleFilterInput();
            }
        });
        pauseButton.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                manager.setPaused(!manager.isPaused());
                syncPauseButton();
            }
        });
        keepScreenButton.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                manager.setKeepScreenOn(!manager.getConfig().isKeepScreenOn());
            }
        });
        shareButton.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                manager.share();
            }
        });
        downloadButton.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                toggleDownloadConfirm();
            }
        });
        clearButton.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                toggleClearConfirm();
            }
        });
        closeButton.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                setCollapsed(true);
            }
        });

        dragArea.setOnTouchListener(new OnTouchListener() {
            @Override
            public boolean onTouch(View v, MotionEvent event) {
                return handleDrag(event);
            }
        });

        addView(header);
    }

    /** Hairline under the header, so the controls read as a title bar and not as log text. */
    private void buildSeparator() {
        separator = new View(getContext());
        separator.setBackgroundColor(Color.parseColor("#33FFFFFF"));
        separator.setLayoutParams(new LayoutParams(LayoutParams.MATCH_PARENT, Math.max(1, dp(1))));
        addView(separator);
    }

    private TextView headerButton(String label) {
        TextView button = smallButton(label);
        LayoutParams params = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        params.setMargins(dp(3), 0, 0, 0);
        button.setLayoutParams(params);
        header.addView(button);
        return button;
    }

    /** Same pill styling as a header button, but not attached to any parent yet. */
    private TextView smallButton(String label) {
        TextView button = new TextView(getContext());
        button.setText(label);
        button.setTextColor(Color.WHITE);
        button.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        button.setTextSize(TypedValue.COMPLEX_UNIT_SP, 9);
        button.setGravity(Gravity.CENTER);
        button.setPadding(dp(6), dp(4), dp(6), dp(4));
        button.setMinHeight(dp(28));
        // Uniform minimum width so the labels, which differ in length, still line up.
        button.setMinWidth(dp(32));

        GradientDrawable background = new GradientDrawable();
        background.setColor(Color.parseColor("#3A3A3A"));
        background.setStroke(dp(1), Color.parseColor("#5A5A5A"));
        background.setCornerRadius(dp(4));
        button.setBackground(background);
        return button;
    }

    /**
     * Row shown under the header when CLR is pressed: clearing is destructive enough that it
     * needs an explicit choice between wiping only what is on screen and wiping the database
     * that backs it, rather than a single button that silently does the more permanent thing.
     */
    private void buildClearConfirm() {
        clearConfirm = new LinearLayout(getContext());
        clearConfirm.setOrientation(HORIZONTAL);
        clearConfirm.setGravity(Gravity.CENTER_VERTICAL);
        clearConfirm.setVisibility(GONE);
        clearConfirm.setLayoutParams(new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        TextView label = new TextView(getContext());
        label.setText("Clear:");
        label.setTextColor(Color.parseColor("#BBBBBB"));
        label.setTypeface(Typeface.MONOSPACE);
        label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 9);
        LayoutParams labelParams = new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f);
        labelParams.setMargins(dp(6), 0, 0, 0);
        label.setLayoutParams(labelParams);
        clearConfirm.addView(label);

        TextView screenButton = smallButton("SCREEN");
        TextView allDataButton = smallButton("ALL DATA");
        TextView cancelButton = smallButton("CANCEL");

        LayoutParams buttonParams = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        buttonParams.setMargins(dp(3), 0, dp(3), dp(4));
        screenButton.setLayoutParams(buttonParams);

        LayoutParams allDataParams = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        allDataParams.setMargins(dp(3), 0, dp(3), dp(4));
        allDataButton.setLayoutParams(allDataParams);
        allDataButton.setTextColor(COLOR_ERROR);

        LayoutParams cancelParams = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        cancelParams.setMargins(dp(3), 0, dp(6), dp(4));
        cancelButton.setLayoutParams(cancelParams);

        screenButton.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                manager.clear();
                hideClearConfirm();
            }
        });
        allDataButton.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                manager.clearAll();
                hideClearConfirm();
            }
        });
        cancelButton.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                hideClearConfirm();
            }
        });

        clearConfirm.addView(screenButton);
        clearConfirm.addView(allDataButton);
        clearConfirm.addView(cancelButton);

        addView(clearConfirm);
    }

    /**
     * Row shown under the header when DL is pressed: exporting always writes every
     * persisted log to Downloads, but whether the database is wiped afterwards is a
     * separate, explicit choice rather than a side effect of exporting.
     */
    private void buildDownloadConfirm() {
        downloadConfirm = new LinearLayout(getContext());
        downloadConfirm.setOrientation(HORIZONTAL);
        downloadConfirm.setGravity(Gravity.CENTER_VERTICAL);
        downloadConfirm.setVisibility(GONE);
        downloadConfirm.setLayoutParams(new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        TextView label = new TextView(getContext());
        label.setText("Export:");
        label.setTextColor(Color.parseColor("#BBBBBB"));
        label.setTypeface(Typeface.MONOSPACE);
        label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 9);
        LayoutParams labelParams = new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f);
        labelParams.setMargins(dp(6), 0, 0, 0);
        label.setLayoutParams(labelParams);
        downloadConfirm.addView(label);

        TextView exportOnlyButton = smallButton("EXPORT");
        TextView exportDeleteButton = smallButton("EXPORT+DEL");
        TextView cancelButton = smallButton("CANCEL");

        LayoutParams exportOnlyParams = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        exportOnlyParams.setMargins(dp(3), 0, dp(3), dp(4));
        exportOnlyButton.setLayoutParams(exportOnlyParams);

        LayoutParams exportDeleteParams = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        exportDeleteParams.setMargins(dp(3), 0, dp(3), dp(4));
        exportDeleteButton.setLayoutParams(exportDeleteParams);
        exportDeleteButton.setTextColor(COLOR_ERROR);

        LayoutParams cancelParams = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        cancelParams.setMargins(dp(3), 0, dp(6), dp(4));
        cancelButton.setLayoutParams(cancelParams);

        exportOnlyButton.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                manager.downloadLogs(false);
                hideDownloadConfirm();
            }
        });
        exportDeleteButton.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                manager.downloadLogs(true);
                hideDownloadConfirm();
            }
        });
        cancelButton.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                hideDownloadConfirm();
            }
        });

        downloadConfirm.addView(exportOnlyButton);
        downloadConfirm.addView(exportDeleteButton);
        downloadConfirm.addView(cancelButton);

        addView(downloadConfirm);
    }

    private void buildFilterInput() {
        filterInput = new EditText(getContext());
        filterInput.setHint("filter tag or message");
        filterInput.setSingleLine(true);
        filterInput.setTextColor(Color.WHITE);
        filterInput.setHintTextColor(Color.parseColor("#777777"));
        filterInput.setTypeface(Typeface.MONOSPACE);
        filterInput.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        filterInput.setPadding(dp(8), dp(4), dp(8), dp(4));
        filterInput.setVisibility(GONE);

        GradientDrawable background = new GradientDrawable();
        background.setColor(Color.parseColor("#22FFFFFF"));
        background.setCornerRadius(dp(4));
        filterInput.setBackground(background);

        LayoutParams params = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        params.setMargins(dp(6), 0, dp(6), dp(4));
        filterInput.setLayoutParams(params);

        filterInput.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                manager.setTextFilter(s.toString());
            }
        });

        addView(filterInput);
    }

    private void buildConsole() {
        scrollView = new ScrollView(getContext());
        scrollView.setVerticalScrollBarEnabled(true);
        scrollView.setFillViewport(true);
        scrollView.setLayoutParams(new LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f));

        console = new TextView(getContext());
        console.setTextColor(COLOR_DEBUG);
        console.setTypeface(Typeface.MONOSPACE);
        // Deliberately not selectable: the selection ActionMode needs an activity context
        // and would blow up in the system-overlay host. SHARE covers getting text out.
        console.setPadding(dp(8), 0, dp(8), dp(8));
        console.setLayoutParams(new ScrollView.LayoutParams(
                LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        scrollView.addView(console);
        addView(scrollView);
    }

    private void buildResizeHandle() {
        // The whole bottom strip resizes, not just the icon: a 16dp arrow is far too small
        // a target for a finger. The icon only says where the gesture lives.
        LinearLayout container = new LinearLayout(getContext());
        container.setOrientation(HORIZONTAL);
        container.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        container.setLayoutParams(new LayoutParams(LayoutParams.MATCH_PARENT, dp(28)));

        resizeIcon = new LogOverlayIcons.ResizeArrow(
                LogOverlayIcons.COLOR_IDLE, dp(16), dp(1) + 0.5f);
        resizeHandle = new View(getContext());
        resizeHandle.setBackground(resizeIcon);

        LayoutParams handleParams = new LayoutParams(dp(16), dp(16));
        handleParams.setMargins(0, 0, dp(8), 0);
        resizeHandle.setLayoutParams(handleParams);
        container.addView(resizeHandle);

        container.setOnTouchListener(new OnTouchListener() {
            @Override
            public boolean onTouch(View v, MotionEvent event) {
                return handleResize(event);
            }
        });

        addView(container);
    }

    private void buildBubble() {
        bubble = new TextView(getContext());
        bubble.setTextColor(Color.WHITE);
        bubble.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        bubble.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        bubble.setGravity(Gravity.CENTER);
        bubble.setText("LOG");
        bubble.setVisibility(GONE);

        GradientDrawable background = new GradientDrawable();
        background.setColor(Color.parseColor("#CC1E1E1E"));
        background.setStroke(dp(1), Color.parseColor("#66FFFFFF"));
        background.setCornerRadius(dp(BUBBLE_DP) / 2f);
        bubble.setBackground(background);
        bubble.setLayoutParams(new LayoutParams(dp(BUBBLE_DP), dp(BUBBLE_DP)));

        bubble.setOnTouchListener(new OnTouchListener() {
            @Override
            public boolean onTouch(View v, MotionEvent event) {
                return handleBubbleTouch(event);
            }
        });

        addView(bubble);
    }

    // ------------------------------------------------------------------
    // Configuration & geometry
    // ------------------------------------------------------------------

    void applyConfig(LogOverlayConfig config) {
        this.config = config;
        setKeepScreenOn(config.isKeepScreenOn());
        console.setTextSize(TypedValue.COMPLEX_UNIT_SP, config.getTextSize());
        applyBackground();
        restoreGeometry();
        setCollapsed(resolveInitialCollapsed());
        syncPauseButton();
        syncKeepScreenButton();
    }

    private boolean resolveInitialCollapsed() {
        if (config.isRememberPosition()) {
            return Preferences.get(getContext(), Preferences.OVERLAY_COLLAPSED,
                    Boolean.valueOf(config.isStartCollapsed()));
        }
        return config.isStartCollapsed();
    }

    private void applyBackground() {
        int alpha = (int) (config.getOpacity() * 255);
        GradientDrawable background = new GradientDrawable();
        background.setColor(Color.argb(alpha, 16, 16, 16));
        background.setStroke(dp(1), Color.argb(alpha, 90, 90, 90));
        background.setCornerRadius(dp(6));
        setBackground(background);
    }

    private void restoreGeometry() {
        DisplayMetrics metrics = getResources().getDisplayMetrics();
        int defaultWidth = (int) (metrics.widthPixels * DEFAULT_WIDTH_RATIO);
        int defaultHeight = (int) (metrics.heightPixels * DEFAULT_HEIGHT_RATIO);
        int defaultX = (metrics.widthPixels - defaultWidth) / 2;
        int defaultY = (metrics.heightPixels - defaultHeight) / 2;

        if (config.isRememberPosition()) {
            panelWidth = Preferences.get(getContext(), Preferences.OVERLAY_WIDTH, defaultWidth);
            panelHeight = Preferences.get(getContext(), Preferences.OVERLAY_HEIGHT, defaultHeight);
            posX = Preferences.get(getContext(), Preferences.OVERLAY_X, defaultX);
            posY = Preferences.get(getContext(), Preferences.OVERLAY_Y, defaultY);
        } else {
            panelWidth = defaultWidth;
            panelHeight = defaultHeight;
            posX = defaultX;
            posY = defaultY;
        }
        expandedX = posX;
        expandedY = posY;
        clampGeometry();
        applyGeometry();
    }

    private void saveGeometry() {
        if (!config.isRememberPosition()) {
            return;
        }
        Context context = getContext();
        Preferences.set(context, Preferences.OVERLAY_COLLAPSED, collapsed);
        Preferences.set(context, Preferences.OVERLAY_WIDTH, panelWidth);
        Preferences.set(context, Preferences.OVERLAY_HEIGHT, panelHeight);
        Preferences.set(context, Preferences.OVERLAY_X, (int) (collapsed ? expandedX : posX));
        Preferences.set(context, Preferences.OVERLAY_Y, (int) (collapsed ? expandedY : posY));
    }

    /** Keeps the whole panel inside the host, so it can never be dragged out of reach. */
    private void clampGeometry() {
        int availableWidth = hostWidth();
        int availableHeight = hostHeight();
        int currentWidth = collapsed ? dp(BUBBLE_DP) : panelWidth;
        int currentHeight = collapsed ? dp(BUBBLE_DP) : panelHeight;

        if (!collapsed) {
            panelWidth = Math.max(dp(MIN_WIDTH_DP), Math.min(panelWidth, availableWidth));
            panelHeight = Math.max(dp(MIN_HEIGHT_DP), Math.min(panelHeight, availableHeight));
            currentWidth = panelWidth;
            currentHeight = panelHeight;
        }

        posX = Math.max(0, Math.min(posX, Math.max(0, availableWidth - currentWidth)));
        posY = Math.max(0, Math.min(posY, Math.max(0, availableHeight - currentHeight)));
    }

    private int hostWidth() {
        if (!manager.isHostedBySystemWindow() && getParent() instanceof ViewGroup) {
            int width = ((ViewGroup) getParent()).getWidth();
            if (width > 0) {
                return width;
            }
        }
        return getResources().getDisplayMetrics().widthPixels;
    }

    private int hostHeight() {
        if (!manager.isHostedBySystemWindow() && getParent() instanceof ViewGroup) {
            int height = ((ViewGroup) getParent()).getHeight();
            if (height > 0) {
                return height;
            }
        }
        return getResources().getDisplayMetrics().heightPixels;
    }

    /**
     * Writes the current position and size into whichever host owns this view: layout
     * params plus translation inside an activity, window params through the
     * {@code WindowManager} when floating over other apps.
     */
    private void applyGeometry() {
        int width = collapsed ? dp(BUBBLE_DP) : panelWidth;
        int height = collapsed ? dp(BUBBLE_DP) : panelHeight;

        ViewGroup.LayoutParams params = getLayoutParams();
        if (params == null) {
            return;
        }

        if (manager.isHostedBySystemWindow() && params instanceof WindowManager.LayoutParams) {
            WindowManager.LayoutParams windowParams = (WindowManager.LayoutParams) params;
            windowParams.width = width;
            windowParams.height = height;
            windowParams.x = (int) posX;
            windowParams.y = (int) posY;
            updateSystemWindow(windowParams);
        } else {
            params.width = width;
            params.height = height;
            setLayoutParams(params);
            setX(posX);
            setY(posY);
        }
    }

    private void updateSystemWindow(WindowManager.LayoutParams params) {
        WindowManager windowManager = (WindowManager) getContext()
                .getApplicationContext().getSystemService(Context.WINDOW_SERVICE);
        if (windowManager == null) {
            return;
        }
        try {
            windowManager.updateViewLayout(this, params);
        } catch (Exception ignored) {
            // View not attached yet; the next attach applies the geometry anyway.
        }
    }

    WindowManager.LayoutParams buildSystemWindowParams() {
        restoreGeometry();
        int type = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                : WindowManager.LayoutParams.TYPE_PHONE;
        WindowManager.LayoutParams params = new WindowManager.LayoutParams(
                collapsed ? dp(BUBBLE_DP) : panelWidth,
                collapsed ? dp(BUBBLE_DP) : panelHeight,
                type,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
                android.graphics.PixelFormat.TRANSLUCENT);
        params.gravity = Gravity.TOP | Gravity.START;
        params.x = (int) posX;
        params.y = (int) posY;
        return params;
    }

    // ------------------------------------------------------------------
    // Collapsed / expanded
    // ------------------------------------------------------------------

    private void setCollapsed(boolean value) {
        if (collapsed == value && bubble.getVisibility() == (value ? VISIBLE : GONE)) {
            return;
        }
        if (value && !collapsed) {
            expandedX = posX;
            expandedY = posY;
        }
        collapsed = value;

        int panelVisibility = value ? GONE : VISIBLE;
        header.setVisibility(panelVisibility);
        separator.setVisibility(panelVisibility);
        scrollView.setVisibility(panelVisibility);
        ((View) resizeHandle.getParent()).setVisibility(panelVisibility);
        if (value) {
            hideFilterInput();
            hideClearConfirm();
            hideDownloadConfirm();
        }
        bubble.setVisibility(value ? VISIBLE : GONE);

        if (!value) {
            posX = expandedX;
            posY = expandedY;
        }
        clampGeometry();
        applyGeometry();
        saveGeometry();
        if (!value) {
            scrollToBottom();
        }
    }

    private boolean handleBubbleTouch(MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downRawX = event.getRawX();
                downRawY = event.getRawY();
                moved = false;
                longPressFired = false;
                postDelayed(longPressRunnable, ViewConfiguration.getLongPressTimeout());
                return true;
            case MotionEvent.ACTION_MOVE:
                float dx = event.getRawX() - downRawX;
                float dy = event.getRawY() - downRawY;
                if (moved || Math.abs(dx) > touchSlop || Math.abs(dy) > touchSlop) {
                    moved = true;
                    removeCallbacks(longPressRunnable);
                    posX += dx;
                    posY += dy;
                    downRawX = event.getRawX();
                    downRawY = event.getRawY();
                    clampGeometry();
                    applyGeometry();
                }
                return true;
            case MotionEvent.ACTION_UP:
                removeCallbacks(longPressRunnable);
                if (longPressFired) {
                    return true;
                }
                if (moved) {
                    saveGeometry();
                } else {
                    setCollapsed(false);
                }
                return true;
            case MotionEvent.ACTION_CANCEL:
                removeCallbacks(longPressRunnable);
                return true;
            default:
                return false;
        }
    }

    /** A long press on the bubble is the only in-panel way to turn the overlay off. */
    private final Runnable longPressRunnable = new Runnable() {
        @Override
        public void run() {
            longPressFired = true;
            manager.disable();
        }
    };

    // ------------------------------------------------------------------
    // Drag & resize
    // ------------------------------------------------------------------

    private boolean handleDrag(MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downRawX = event.getRawX();
                downRawY = event.getRawY();
                highlightGrip(true);
                return true;
            case MotionEvent.ACTION_MOVE:
                posX += event.getRawX() - downRawX;
                posY += event.getRawY() - downRawY;
                downRawX = event.getRawX();
                downRawY = event.getRawY();
                clampGeometry();
                applyGeometry();
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                highlightGrip(false);
                saveGeometry();
                return true;
            default:
                return false;
        }
    }

    private boolean handleResize(MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downRawX = event.getRawX();
                downRawY = event.getRawY();
                highlightHandle(true);
                return true;
            case MotionEvent.ACTION_MOVE:
                panelWidth += (int) (event.getRawX() - downRawX);
                panelHeight += (int) (event.getRawY() - downRawY);
                downRawX = event.getRawX();
                downRawY = event.getRawY();
                clampGeometry();
                applyGeometry();
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                highlightHandle(false);
                saveGeometry();
                return true;
            default:
                return false;
        }
    }

    private void highlightHandle(boolean pressed) {
        resizeIcon.setColor(pressed ? LogOverlayIcons.COLOR_ACTIVE : LogOverlayIcons.COLOR_IDLE);
    }

    private void highlightGrip(boolean pressed) {
        gripIcon.setColor(pressed ? LogOverlayIcons.COLOR_ACTIVE : LogOverlayIcons.COLOR_IDLE);
    }

    // ------------------------------------------------------------------
    // Filter input
    // ------------------------------------------------------------------

    private void toggleFilterInput() {
        if (filterInput.getVisibility() == VISIBLE) {
            hideFilterInput();
        } else {
            hideClearConfirm();
            hideDownloadConfirm();
            filterInput.setVisibility(VISIBLE);
            setSystemWindowFocusable(true);
            filterInput.requestFocus();
        }
    }

    private void hideFilterInput() {
        filterInput.setVisibility(GONE);
        filterInput.setText("");
        setSystemWindowFocusable(false);
        manager.setTextFilter("");
    }

    private void toggleClearConfirm() {
        if (clearConfirm.getVisibility() == VISIBLE) {
            hideClearConfirm();
        } else {
            hideFilterInput();
            hideDownloadConfirm();
            clearConfirm.setVisibility(VISIBLE);
        }
    }

    private void hideClearConfirm() {
        clearConfirm.setVisibility(GONE);
    }

    private void toggleDownloadConfirm() {
        if (downloadConfirm.getVisibility() == VISIBLE) {
            hideDownloadConfirm();
        } else {
            hideFilterInput();
            hideClearConfirm();
            downloadConfirm.setVisibility(VISIBLE);
        }
    }

    private void hideDownloadConfirm() {
        downloadConfirm.setVisibility(GONE);
    }

    /**
     * A system overlay is created non-focusable so it never steals input from the app
     * underneath; the filter box is the one moment it must accept keystrokes.
     */
    private void setSystemWindowFocusable(boolean focusable) {
        if (!manager.isHostedBySystemWindow()) {
            return;
        }
        ViewGroup.LayoutParams params = getLayoutParams();
        if (!(params instanceof WindowManager.LayoutParams)) {
            return;
        }
        WindowManager.LayoutParams windowParams = (WindowManager.LayoutParams) params;
        if (focusable) {
            windowParams.flags &= ~WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE;
        } else {
            windowParams.flags |= WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE;
        }
        updateSystemWindow(windowParams);
    }

    private void syncPauseButton() {
        boolean paused = manager.isPaused();
        pauseButton.setText(paused ? "RUN" : "PAUSE");
        pauseButton.setTextColor(paused ? COLOR_WARN : Color.WHITE);
    }

    /** Reflects whether the panel is holding the screen awake, an explicit user toggle. */
    private void syncKeepScreenButton() {
        boolean keepOn = config.isKeepScreenOn();
        keepScreenButton.setTextColor(keepOn ? COLOR_WARN : Color.WHITE);
    }

    // ------------------------------------------------------------------
    // Rendering
    // ------------------------------------------------------------------

    /**
     * Paints the given entries, replacing whatever was on screen.
     * <p>
     * A full repaint on every flush, rather than appending to the text already displayed:
     * the buffer is bounded to a few hundred lines so the cost is negligible, and it avoids
     * both a delivery cursor that could drift out of sync and mutating a
     * {@link SpannableStringBuilder} that the {@link TextView} is already holding — which is
     * not something a TextView supports.
     */
    void render(List<LogOverlayManager.Entry> entries) {
        SpannableStringBuilder text = new SpannableStringBuilder();
        int count = entries == null ? 0 : entries.size();
        if (entries != null) {
            for (LogOverlayManager.Entry entry : entries) {
                int start = text.length();
                text.append(formatLine(entry)).append('\n');
                text.setSpan(new ForegroundColorSpan(colorFor(entry.level)),
                        start, text.length(), Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
        }
        visibleCount = count;
        console.setText(text);
        updateTitle();
        scrollToBottom();
    }

    private void updateTitle() {
        String filter = manager.getTextFilter();
        StringBuilder text = new StringBuilder("RestLog ").append(visibleCount);
        if (!filter.isEmpty()) {
            text.append(" /").append(filter);
        }
        title.setText(text);
        bubble.setText("LOG\n" + visibleCount);
    }

    private void scrollToBottom() {
        if (manager.isPaused()) {
            return;
        }
        removeCallbacks(scrollRunnable);
        postDelayed(scrollRunnable, 50);
    }

    private final Runnable scrollRunnable = new Runnable() {
        @Override
        public void run() {
            scrollView.fullScroll(ScrollView.FOCUS_DOWN);
        }
    };

    /**
     * {@code HH:mm:ss [L] tag  message} — the same shape the file appender writes.
     * Line breaks inside the message are flattened so one record is always one line, which
     * keeps the entry count and the line count the same thing.
     */
    static String formatLine(LogOverlayManager.Entry entry) {
        String time;
        synchronized (TIME_FORMAT) {
            time = TIME_FORMAT.format(new Date(entry.date));
        }
        String line = time + " [" + levelLetter(entry.level) + "] "
                + (entry.tag == null ? "" : entry.tag) + "  "
                + (entry.message == null ? "" : entry.message);
        return line.replace('\n', ' ').replace('\r', ' ');
    }

    private static String levelLetter(int level) {
        Level value = Level.fromValue(level);
        if (value == null) {
            return "?";
        }
        switch (value) {
            case ERROR:
                return "E";
            case WARN:
                return "W";
            case INFO:
                return "I";
            case DEBUG:
                return "D";
            default:
                return "V";
        }
    }

    private static int colorFor(int level) {
        Level value = Level.fromValue(level);
        if (value == null) {
            return COLOR_DEBUG;
        }
        switch (value) {
            case ERROR:
                return COLOR_ERROR;
            case WARN:
                return COLOR_WARN;
            case INFO:
                return COLOR_INFO;
            case DEBUG:
                return COLOR_DEBUG;
            default:
                return COLOR_VERBOSE;
        }
    }

    private int dp(int value) {
        return (int) (value * density + 0.5f);
    }

    @Override
    protected void onDetachedFromWindow() {
        removeCallbacks(scrollRunnable);
        removeCallbacks(longPressRunnable);
        super.onDetachedFromWindow();
    }
}
