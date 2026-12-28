package ml.puredark.hviewer.ui.preferences;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.os.Build;
import androidx.coordinatorlayout.widget.CoordinatorLayout;
import androidx.core.content.ContextCompat;
import androidx.core.view.ViewCompat;
import android.text.InputType;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.ScrollView;
import android.widget.TextView;

import ml.puredark.hviewer.R;

/**
 * Unified Family-inspired floating rounded sheet system (adapted from 21ar/open-ui:
 * Family 1138593296 / 1832175196 & Airbnb 1777369751).
 *
 * All secondary menus, pickers, number steppers, text inputs, confirmations, and
 * log viewers float cleanly with 12dp margins and 28dp rounded corners on all 4 sides.
 */
public final class OpenUiSheet {

    private OpenUiSheet() {}

    public interface OptionCallback {
        void onSelected(int index);
    }

    public interface NumberCallback {
        void onConfirmed(int value);
    }

    public interface InputCallback {
        void onConfirmed(String text);
    }

    /** Actions of the error-report sheet; any may be null. */
    public interface ErrorReportCallback {
        void onUpload();
        void onIssue();
        void onNeverShow();
    }

    /** Creates a floating rounded sheet dialog wrapping the given content view. */
    public static Dialog createFloatingDialog(Context ctx, View contentView) {
        Dialog dialog = new Dialog(ctx, R.style.OpenUiSheetDialog);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);

        float d = ctx.getResources().getDisplayMetrics().density;
        int m = (int) (12 * d);

        FrameLayout outer = new FrameLayout(ctx);
        outer.setPadding(m, m, m, m);

        FrameLayout card = new FrameLayout(ctx);
        card.setBackgroundResource(R.drawable.bg_openui_floating_sheet);
        card.addView(contentView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        outer.addView(card, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        dialog.setContentView(outer);
        dialog.setCanceledOnTouchOutside(true);

        Window w = dialog.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setGravity(Gravity.BOTTOM);
            w.setLayout(WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.WRAP_CONTENT);
            w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        }
        return dialog;
    }

    private static LinearLayout createSheetRoot(Context ctx, String title, final Dialog[] holder) {
        float d = ctx.getResources().getDisplayMetrics().density;
        LinearLayout root = new LinearLayout(ctx);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding((int) (20 * d), (int) (20 * d), (int) (20 * d), (int) (20 * d));

        LinearLayout header = new LinearLayout(ctx);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams headerLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        headerLp.bottomMargin = (int) (16 * d);

        TextView titleTv = new TextView(ctx);
        titleTv.setText(title);
        titleTv.setTextSize(19);
        titleTv.setTextColor(ml.puredark.hviewer.HViewerApplication.mContext.getResources().getColor(R.color.m3e_on_surface));
        titleTv.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        header.addView(titleTv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        ImageView closeBtn = new ImageView(ctx);
        closeBtn.setImageResource(R.drawable.ic_m3_close);
        closeBtn.setBackgroundResource(R.drawable.bg_openui_circle_btn);
        int p = (int) (7 * d);
        closeBtn.setPadding(p, p, p, p);
        closeBtn.setClickable(true);
        closeBtn.setFocusable(true);
        closeBtn.setOnClickListener(v -> {
            if (holder[0] != null) holder[0].dismiss();
        });
        int sz = (int) (32 * d);
        header.addView(closeBtn, new LinearLayout.LayoutParams(sz, sz));

        root.addView(header, headerLp);
        return root;
    }

    private static LinearLayout createFooterButtons(
            Context ctx, String cancelText, String confirmText,
            boolean destructive, View.OnClickListener onCancel, View.OnClickListener onConfirm) {
        float d = ctx.getResources().getDisplayMetrics().density;
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rowLp.topMargin = (int) (16 * d);
        row.setLayoutParams(rowLp);

        int h = (int) (48 * d);

        TextView cancelBtn = new TextView(ctx);
        cancelBtn.setText(cancelText);
        cancelBtn.setTextSize(15);
        cancelBtn.setTextColor(ml.puredark.hviewer.HViewerApplication.mContext.getResources().getColor(R.color.m3e_on_surface));
        cancelBtn.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        cancelBtn.setGravity(Gravity.CENTER);
        cancelBtn.setBackgroundResource(R.drawable.bg_openui_btn_secondary);
        cancelBtn.setClickable(true);
        cancelBtn.setFocusable(true);
        PreferenceCardHelper.attachPressFeedback(cancelBtn);
        cancelBtn.setOnClickListener(onCancel);
        LinearLayout.LayoutParams lpL = new LinearLayout.LayoutParams(0, h, 1f);
        lpL.rightMargin = (int) (6 * d);
        row.addView(cancelBtn, lpL);

        TextView okBtn = new TextView(ctx);
        okBtn.setText(confirmText);
        okBtn.setTextSize(15);
        okBtn.setTextColor(0xFFFFFFFF);
        okBtn.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        okBtn.setGravity(Gravity.CENTER);
        okBtn.setBackgroundResource(destructive
                ? R.drawable.bg_openui_btn_danger : R.drawable.bg_openui_btn_primary);
        okBtn.setClickable(true);
        okBtn.setFocusable(true);
        PreferenceCardHelper.attachPressFeedback(okBtn);
        okBtn.setOnClickListener(onConfirm);
        LinearLayout.LayoutParams lpR = new LinearLayout.LayoutParams(0, h, 1f);
        lpR.leftMargin = (int) (6 * d);
        row.addView(okBtn, lpR);

        return row;
    }

    /** Family-style floating single-choice option sheet. */
    public static void showOptions(Context ctx, String title, CharSequence[] entries,
                                   int selectedIndex, final OptionCallback callback) {
        final Dialog[] holder = new Dialog[1];
        float d = ctx.getResources().getDisplayMetrics().density;
        LinearLayout root = createSheetRoot(ctx, title, holder);

        for (int i = 0; i < entries.length; i++) {
            final int idx = i;
            boolean selected = (i == selectedIndex);
            LinearLayout row = new LinearLayout(ctx);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setBackgroundResource(selected
                    ? R.drawable.bg_openui_row_selected : R.drawable.bg_openui_row);
            row.setPadding((int) (18 * d), (int) (15 * d), (int) (16 * d), (int) (15 * d));
            row.setClickable(true);
            row.setFocusable(true);
            PreferenceCardHelper.attachPressFeedback(row);

            TextView tv = new TextView(ctx);
            tv.setText(entries[i]);
            tv.setTextSize(15.5f);
            tv.setTextColor(selected ? ml.puredark.hviewer.HViewerApplication.mContext.getResources().getColor(R.color.oi_selected_text) : ml.puredark.hviewer.HViewerApplication.mContext.getResources().getColor(R.color.m3e_on_surface));
            tv.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            row.addView(tv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            if (selected) {
                ImageView check = new ImageView(ctx);
                check.setImageResource(R.drawable.ic_m3_check);
                int csz = (int) (20 * d);
                row.addView(check, new LinearLayout.LayoutParams(csz, csz));
            }

            row.setOnClickListener(v -> {
                if (holder[0] != null) holder[0].dismiss();
                if (callback != null) callback.onSelected(idx);
            });

            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (i < entries.length - 1) lp.bottomMargin = (int) (8 * d);
            root.addView(row, lp);
        }

        holder[0] = createFloatingDialog(ctx, root);
        holder[0].show();
    }

    /**
     * Airbnb (1777369751) + Family (1138593296) inspired floating number stepper sheet
     * with spring-bouncing giant display counter and optional quick preset chips.
     */
    public static void showNumberStepper(Context ctx, String title, String unit,
                                         int current, final int min, final int max,
                                         final int step, int[] presets,
                                         final NumberCallback callback) {
        final Dialog[] holder = new Dialog[1];
        final int[] value = {Math.max(min, Math.min(max, current))};
        float d = ctx.getResources().getDisplayMetrics().density;
        LinearLayout root = createSheetRoot(ctx, title, holder);

        // Counter row: [ − ]   44sp Value + unit   [ + ]
        LinearLayout counterRow = new LinearLayout(ctx);
        counterRow.setOrientation(LinearLayout.HORIZONTAL);
        counterRow.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams crLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        crLp.topMargin = (int) (6 * d);
        crLp.bottomMargin = (int) (14 * d);

        int btnSize = (int) (48 * d);
        final TextView minusBtn = new TextView(ctx);
        minusBtn.setText("−");
        minusBtn.setTextSize(24);
        minusBtn.setTextColor(ml.puredark.hviewer.HViewerApplication.mContext.getResources().getColor(R.color.m3e_on_surface));
        minusBtn.setGravity(Gravity.CENTER);
        minusBtn.setBackgroundResource(R.drawable.bg_openui_circle_btn);
        minusBtn.setClickable(true);
        minusBtn.setFocusable(true);
        PreferenceCardHelper.attachPressFeedback(minusBtn);

        LinearLayout centerBox = new LinearLayout(ctx);
        centerBox.setOrientation(LinearLayout.VERTICAL);
        centerBox.setGravity(Gravity.CENTER_HORIZONTAL);
        LinearLayout.LayoutParams centerLp = new LinearLayout.LayoutParams(
                (int) (136 * d), ViewGroup.LayoutParams.WRAP_CONTENT);

        final TextView numTv = new TextView(ctx);
        numTv.setText(String.valueOf(value[0]));
        numTv.setTextSize(42);
        numTv.setTextColor(ml.puredark.hviewer.HViewerApplication.mContext.getResources().getColor(R.color.m3e_on_surface));
        numTv.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        numTv.setGravity(Gravity.CENTER);
        centerBox.addView(numTv);

        if (!TextUtils.isEmpty(unit)) {
            TextView unitTv = new TextView(ctx);
            unitTv.setText(unit);
            unitTv.setTextSize(13);
            unitTv.setTextColor(ml.puredark.hviewer.HViewerApplication.mContext.getResources().getColor(R.color.m3e_on_surface_variant));
            unitTv.setGravity(Gravity.CENTER);
            centerBox.addView(unitTv);
        }

        final TextView plusBtn = new TextView(ctx);
        plusBtn.setText("+");
        plusBtn.setTextSize(24);
        plusBtn.setTextColor(ml.puredark.hviewer.HViewerApplication.mContext.getResources().getColor(R.color.m3e_on_surface));
        plusBtn.setGravity(Gravity.CENTER);
        plusBtn.setBackgroundResource(R.drawable.bg_openui_circle_btn);
        plusBtn.setClickable(true);
        plusBtn.setFocusable(true);
        PreferenceCardHelper.attachPressFeedback(plusBtn);

        counterRow.addView(minusBtn, new LinearLayout.LayoutParams(btnSize, btnSize));
        counterRow.addView(centerBox, centerLp);
        counterRow.addView(plusBtn, new LinearLayout.LayoutParams(btnSize, btnSize));
        root.addView(counterRow, crLp);

        final TextView[] presetViews = presets != null ? new TextView[presets.length] : null;
        final Runnable syncUi = () -> {
            numTv.setText(String.valueOf(value[0]));
            numTv.setScaleX(0.92f);
            numTv.setScaleY(0.92f);
            numTv.animate().scaleX(1f).scaleY(1f).setDuration(180)
                    .setInterpolator(new OvershootInterpolator(1.8f)).start();
            minusBtn.setAlpha(value[0] <= min ? 0.35f : 1f);
            plusBtn.setAlpha(value[0] >= max ? 0.35f : 1f);
            if (presetViews != null) {
                for (int i = 0; i < presets.length; i++) {
                    boolean active = (presets[i] == value[0]);
                    presetViews[i].setBackgroundResource(active
                            ? R.drawable.bg_openui_row_selected : R.drawable.bg_openui_row);
                    presetViews[i].setTextColor(active ? ml.puredark.hviewer.HViewerApplication.mContext.getResources().getColor(R.color.oi_selected_text) : ml.puredark.hviewer.HViewerApplication.mContext.getResources().getColor(R.color.m3e_on_surface_variant));
                }
            }
        };

        minusBtn.setOnClickListener(v -> {
            if (value[0] > min) {
                value[0] = Math.max(min, value[0] - step);
                syncUi.run();
            }
        });
        plusBtn.setOnClickListener(v -> {
            if (value[0] < max) {
                value[0] = Math.min(max, value[0] + step);
                syncUi.run();
            }
        });

        // Quick preset pill row
        if (presets != null && presets.length > 0) {
            LinearLayout presetRow = new LinearLayout(ctx);
            presetRow.setOrientation(LinearLayout.HORIZONTAL);
            presetRow.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams prLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            prLp.bottomMargin = (int) (4 * d);

            for (int i = 0; i < presets.length; i++) {
                final int pVal = presets[i];
                TextView chip = new TextView(ctx);
                chip.setText(pVal + (TextUtils.isEmpty(unit) ? "" : " " + unit));
                chip.setTextSize(13);
                chip.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
                chip.setGravity(Gravity.CENTER);
                chip.setPadding((int) (10 * d), (int) (8 * d), (int) (10 * d), (int) (8 * d));
                chip.setClickable(true);
                chip.setFocusable(true);
                PreferenceCardHelper.attachPressFeedback(chip);
                chip.setOnClickListener(v -> {
                    value[0] = pVal;
                    syncUi.run();
                });
                presetViews[i] = chip;
                LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                if (i > 0) clp.leftMargin = (int) (6 * d);
                presetRow.addView(chip, clp);
            }
            root.addView(presetRow, prLp);
        }

        // Initial state without bounce
        numTv.setText(String.valueOf(value[0]));
        minusBtn.setAlpha(value[0] <= min ? 0.35f : 1f);
        plusBtn.setAlpha(value[0] >= max ? 0.35f : 1f);
        if (presetViews != null) {
            for (int i = 0; i < presets.length; i++) {
                boolean active = (presets[i] == value[0]);
                presetViews[i].setBackgroundResource(active
                        ? R.drawable.bg_openui_row_selected : R.drawable.bg_openui_row);
                presetViews[i].setTextColor(active ? ml.puredark.hviewer.HViewerApplication.mContext.getResources().getColor(R.color.oi_selected_text) : ml.puredark.hviewer.HViewerApplication.mContext.getResources().getColor(R.color.m3e_on_surface_variant));
            }
        }

        root.addView(createFooterButtons(ctx, "取消", "保存", false,
                v -> { if (holder[0] != null) holder[0].dismiss(); },
                v -> {
                    if (holder[0] != null) holder[0].dismiss();
                    if (callback != null) callback.onConfirmed(value[0]);
                }));

        holder[0] = createFloatingDialog(ctx, root);
        holder[0].show();
    }

    /** Family-style floating confirmation sheet with optional destructive red button. */
    public static void showConfirm(Context ctx, String title, String message,
                                   String confirmText, boolean destructive,
                                   final Runnable onConfirm) {
        final Dialog[] holder = new Dialog[1];
        float d = ctx.getResources().getDisplayMetrics().density;
        LinearLayout root = createSheetRoot(ctx, title, holder);

        if (!TextUtils.isEmpty(message)) {
            TextView msgTv = new TextView(ctx);
            msgTv.setText(message);
            msgTv.setTextSize(14);
            msgTv.setLineSpacing(3 * d, 1f);
            msgTv.setTextColor(ml.puredark.hviewer.HViewerApplication.mContext.getResources().getColor(R.color.m3e_on_surface_variant));
            msgTv.setBackgroundResource(R.drawable.bg_openui_input);
            msgTv.setPadding((int) (16 * d), (int) (14 * d), (int) (16 * d), (int) (14 * d));
            root.addView(msgTv, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }

        root.addView(createFooterButtons(ctx, "取消", confirmText, destructive,
                v -> { if (holder[0] != null) holder[0].dismiss(); },
                v -> {
                    if (holder[0] != null) holder[0].dismiss();
                    if (onConfirm != null) onConfirm.run();
                }));

        holder[0] = createFloatingDialog(ctx, root);
        holder[0].show();
    }

    /**
     * Error-report sheet: assessment card, primary "直接上传日志",
     * secondary "去 GitHub 提 Issue", and 忽略 / 再也不显示 text actions.
     */
    public static void showErrorReport(Context ctx, String title, String message,
                                       final ErrorReportCallback callback) {
        final Dialog[] holder = new Dialog[1];
        float d = ctx.getResources().getDisplayMetrics().density;
        LinearLayout root = createSheetRoot(ctx, title, holder);

        if (!TextUtils.isEmpty(message)) {
            TextView msgTv = new TextView(ctx);
            msgTv.setText(message);
            msgTv.setTextSize(14);
            msgTv.setLineSpacing(3 * d, 1f);
            msgTv.setTextColor(ml.puredark.hviewer.HViewerApplication.mContext.getResources().getColor(R.color.m3e_on_surface_variant));
            msgTv.setBackgroundResource(R.drawable.bg_openui_input);
            msgTv.setPadding((int) (16 * d), (int) (14 * d), (int) (16 * d), (int) (14 * d));
            LinearLayout.LayoutParams msgLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            msgLp.bottomMargin = (int) (14 * d);
            root.addView(msgTv, msgLp);
        }

        root.addView(errorReportButton(ctx, "直接上传日志", true, v -> {
            if (holder[0] != null) holder[0].dismiss();
            if (callback != null) callback.onUpload();
        }));
        LinearLayout.LayoutParams issueLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, (int) (48 * d));
        issueLp.topMargin = (int) (10 * d);
        root.addView(errorReportButton(ctx, "去 GitHub 提 Issue", false, v -> {
            if (holder[0] != null) holder[0].dismiss();
            if (callback != null) callback.onIssue();
        }), issueLp);

        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rowLp.topMargin = (int) (8 * d);
        row.setLayoutParams(rowLp);
        row.addView(errorReportTextAction(ctx, "忽略", v -> {
            if (holder[0] != null) holder[0].dismiss();
        }), new LinearLayout.LayoutParams(0, (int) (44 * d), 1f));
        row.addView(errorReportTextAction(ctx, "再也不显示", v -> {
            if (holder[0] != null) holder[0].dismiss();
            if (callback != null) callback.onNeverShow();
        }), new LinearLayout.LayoutParams(0, (int) (44 * d), 1f));
        root.addView(row);

        holder[0] = createFloatingDialog(ctx, root);
        holder[0].show();
    }

    private static TextView errorReportButton(Context ctx, String text, boolean primary,
                                              View.OnClickListener onClick) {
        float d = ctx.getResources().getDisplayMetrics().density;
        TextView btn = new TextView(ctx);
        btn.setText(text);
        btn.setTextSize(15);
        btn.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        btn.setGravity(Gravity.CENTER);
        btn.setTextColor(primary ? 0xFFFFFFFF
                : ml.puredark.hviewer.HViewerApplication.mContext.getResources().getColor(R.color.m3e_on_surface));
        btn.setBackgroundResource(primary
                ? R.drawable.bg_openui_btn_primary : R.drawable.bg_openui_btn_secondary);
        btn.setClickable(true);
        btn.setFocusable(true);
        PreferenceCardHelper.attachPressFeedback(btn);
        btn.setOnClickListener(onClick);
        btn.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, (int) (48 * d)));
        return btn;
    }

    private static TextView errorReportTextAction(Context ctx, String text,
                                                  View.OnClickListener onClick) {
        TextView btn = new TextView(ctx);
        btn.setText(text);
        btn.setTextSize(14);
        btn.setGravity(Gravity.CENTER);
        btn.setTextColor(ml.puredark.hviewer.HViewerApplication.mContext.getResources().getColor(R.color.m3e_on_surface_variant));
        btn.setClickable(true);
        btn.setFocusable(true);
        PreferenceCardHelper.attachPressFeedback(btn);
        btn.setOnClickListener(onClick);
        return btn;
    }

    /** Family-style floating text input sheet. */
    public static void showInput(Context ctx, String title, String subtitle,
                                 String hint, String initialText, boolean multiline,
                                 String confirmText, final InputCallback callback) {
        showInput(ctx, title, subtitle, hint, initialText, multiline,
                InputType.TYPE_CLASS_TEXT, confirmText, callback);
    }

    /** Family-style floating input sheet with explicit InputType (e.g. numeric page jump). */
    public static void showInput(Context ctx, String title, String subtitle,
                                 String hint, String initialText, boolean multiline,
                                 int inputType, String confirmText, final InputCallback callback) {
        final Dialog[] holder = new Dialog[1];
        float d = ctx.getResources().getDisplayMetrics().density;
        LinearLayout root = createSheetRoot(ctx, title, holder);

        if (!TextUtils.isEmpty(subtitle)) {
            TextView subTv = new TextView(ctx);
            subTv.setText(subtitle);
            subTv.setTextSize(13);
            subTv.setLineSpacing(2 * d, 1f);
            subTv.setTextColor(ml.puredark.hviewer.HViewerApplication.mContext.getResources().getColor(R.color.m3e_on_surface_variant));
            LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            slp.bottomMargin = (int) (12 * d);
            root.addView(subTv, slp);
        }

        final EditText input = new EditText(ctx);
        input.setHint(hint);
        if (!TextUtils.isEmpty(initialText)) {
            input.setText(initialText);
            input.setSelection(initialText.length());
        }
        input.setTextSize(15f);
        input.setTextColor(ml.puredark.hviewer.HViewerApplication.mContext.getResources().getColor(R.color.m3e_on_surface));
        input.setHintTextColor(ml.puredark.hviewer.HViewerApplication.mContext.getResources().getColor(R.color.m3e_on_surface_variant));
        input.setBackgroundResource(R.drawable.bg_openui_input);
        input.setPadding((int) (16 * d), (int) (14 * d), (int) (16 * d), (int) (14 * d));
        if (multiline) {
            input.setMinLines(5);
            input.setMaxLines(9);
            input.setGravity(Gravity.TOP | Gravity.START);
        } else {
            input.setInputType(inputType);
            input.setSingleLine(true);
        }
        root.addView(input, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        root.addView(createFooterButtons(ctx, "取消", confirmText, false,
                v -> { if (holder[0] != null) holder[0].dismiss(); },
                v -> {
                    String val = input.getText() != null ? input.getText().toString() : "";
                    if (holder[0] != null) holder[0].dismiss();
                    if (callback != null) callback.onConfirmed(val);
                }));

        holder[0] = createFloatingDialog(ctx, root);
        holder[0].show();
    }

    /** Family-style floating monospace log viewer sheet. */
    public static void showLog(Context ctx, String title, String logText,
                               final Runnable onCopy) {
        final Dialog[] holder = new Dialog[1];
        float d = ctx.getResources().getDisplayMetrics().density;
        LinearLayout root = createSheetRoot(ctx, title, holder);

        ScrollView sv = new ScrollView(ctx);
        sv.setBackgroundResource(R.drawable.bg_openui_input);
        TextView tv = new TextView(ctx);
        tv.setText(logText);
        tv.setTextSize(11.5f);
        tv.setTypeface(Typeface.MONOSPACE);
        tv.setTextColor(ml.puredark.hviewer.HViewerApplication.mContext.getResources().getColor(R.color.m3e_on_surface));
        tv.setLineSpacing(2 * d, 1f);
        tv.setTextIsSelectable(true);
        tv.setPadding((int) (14 * d), (int) (12 * d), (int) (14 * d), (int) (12 * d));
        sv.addView(tv);
        root.addView(sv, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, (int) (260 * d)));

        root.addView(createFooterButtons(ctx, "关闭", "复制日志", false,
                v -> { if (holder[0] != null) holder[0].dismiss(); },
                v -> {
                    if (holder[0] != null) holder[0].dismiss();
                    if (onCopy != null) onCopy.run();
                }));

        holder[0] = createFloatingDialog(ctx, root);
        holder[0].show();
    }

    /** Action descriptor for open-ui floating popover menus. */
    public static final class PopoverItem {
        public final int iconRes;
        public final String title;
        public final Runnable action;

        public PopoverItem(int iconRes, String title, Runnable action) {
            this.iconRes = iconRes;
            this.title = title;
            this.action = action;
        }
    }

    /**
     * Sleek open-ui floating rounded popover menu anchored cleanly below the top-right toolbar.
     * Replaces Android's sharp-cornered white system overflow ListPopupWindow.
     */
    public static void showPopoverMenu(Activity activity, View anchor, PopoverItem[] items) {
        if (activity == null || anchor == null || items == null || items.length == 0) return;
        float d = activity.getResources().getDisplayMetrics().density;
        final PopupWindow[] holder = new PopupWindow[1];

        FrameLayout outer = new FrameLayout(activity);
        int padShadow = (int) (10 * d);
        outer.setPadding(padShadow, (int) (4 * d), (int) (12 * d), padShadow);
        outer.setClipChildren(false);
        outer.setClipToPadding(false);

        LinearLayout card = new LinearLayout(activity);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackgroundResource(R.drawable.bg_openui_popover);
        int innerPad = (int) (8 * d);
        card.setPadding(innerPad, innerPad, innerPad, innerPad);
        ViewCompat.setElevation(card, 14 * d);

        int menuWidth = (int) (212 * d);
        for (int i = 0; i < items.length; i++) {
            final PopoverItem item = items[i];
            LinearLayout row = new LinearLayout(activity);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setBackgroundResource(R.drawable.bg_openui_popover_item);
            row.setPadding((int) (10 * d), (int) (10 * d), (int) (14 * d), (int) (10 * d));
            row.setClickable(true);
            row.setFocusable(true);
            PreferenceCardHelper.attachPressFeedback(row);

            FrameLayout badge = new FrameLayout(activity);
            badge.setBackgroundResource(R.drawable.bg_openui_popover_badge);
            int badgeSz = (int) (34 * d);
            ImageView icon = new ImageView(activity);
            icon.setImageResource(item.iconRes);
            int iconSz = (int) (19 * d);
            FrameLayout.LayoutParams iconLp = new FrameLayout.LayoutParams(iconSz, iconSz, Gravity.CENTER);
            badge.addView(icon, iconLp);

            LinearLayout.LayoutParams badgeLp = new LinearLayout.LayoutParams(badgeSz, badgeSz);
            badgeLp.rightMargin = (int) (12 * d);
            row.addView(badge, badgeLp);

            TextView label = new TextView(activity);
            label.setText(item.title);
            label.setTextSize(15);
            label.setTextColor(ml.puredark.hviewer.HViewerApplication.mContext.getResources().getColor(R.color.m3e_on_surface));
            label.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            row.addView(label, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            row.setOnClickListener(v -> {
                if (holder[0] != null) holder[0].dismiss();
                if (item.action != null) item.action.run();
            });

            LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (i < items.length - 1) rowLp.bottomMargin = (int) (2 * d);
            card.addView(row, rowLp);
        }

        outer.addView(card, new FrameLayout.LayoutParams(menuWidth, ViewGroup.LayoutParams.WRAP_CONTENT));

        PopupWindow popup = new PopupWindow(outer,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                true);
        popup.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        popup.setOutsideTouchable(true);
        popup.setElevation(0f);
        holder[0] = popup;

        int[] loc = new int[2];
        anchor.getLocationInWindow(loc);
        int topY = loc[1] + anchor.getHeight() - (int) (4 * d);
        popup.showAtLocation(anchor, Gravity.TOP | Gravity.END, 0, topY);

        card.setPivotX(menuWidth);
        card.setPivotY(0f);
        card.setScaleX(0.86f);
        card.setScaleY(0.86f);
        card.setAlpha(0f);
        card.animate()
                .scaleX(1f)
                .scaleY(1f)
                .alpha(1f)
                .setDuration(190)
                .setInterpolator(new DecelerateInterpolator(2.0f))
                .start();
    }

    /** Applies seamless Material 3 Expressive light status & navigation bar chrome. */
    public static void applyLightChrome(Activity activity, CoordinatorLayout coordinatorLayout) {
        if (activity == null) return;
        if (coordinatorLayout != null) {
            coordinatorLayout.setStatusBarBackground(null);
        }
        int surfaceColor = ContextCompat.getColor(activity, R.color.m3e_surface);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            activity.getWindow().setStatusBarColor(surfaceColor);
            activity.getWindow().setNavigationBarColor(surfaceColor);
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            int flags = activity.getWindow().getDecorView().getSystemUiVisibility()
                    | View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
            if (Build.VERSION.SDK_INT >= 26) {
                flags |= 0x00000010; // View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
            }
            activity.getWindow().getDecorView().setSystemUiVisibility(flags);
        }
    }
}
