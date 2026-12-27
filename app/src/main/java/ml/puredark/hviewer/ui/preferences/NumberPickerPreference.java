package ml.puredark.hviewer.ui.preferences;

import android.content.Context;
import android.content.res.TypedArray;
import android.preference.DialogPreference;
import android.util.AttributeSet;
import android.util.Log;

import ml.puredark.hviewer.R;

/**
 * NumberPickerPreference upgraded to open an Airbnb + Family inspired
 * floating stepper sheet (21ar/open-ui 1777369751 / 1138593296).
 */
public class NumberPickerPreference extends DialogPreference {
    private static final String TAG = NumberPickerPreference.class.getSimpleName();
    private int minValue = 0;
    private int maxValue = 10;
    private String summaryPattern = "%s";
    private int numValue;

    public NumberPickerPreference(Context context, AttributeSet attrs) {
        super(context, attrs);
        this.numValue = this.minValue;
        this.init(attrs);
    }

    public NumberPickerPreference(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        this.numValue = this.minValue;
        this.init(attrs);
    }

    private void init(AttributeSet attrs) {
        TypedArray a = this.getContext().obtainStyledAttributes(attrs, R.styleable.NumberPickerPreference);
        this.maxValue = a.getInt(R.styleable.NumberPickerPreference_MaxValue, this.maxValue);
        this.minValue = a.getInt(R.styleable.NumberPickerPreference_MinValue, this.minValue);
        String pat = a.getString(R.styleable.NumberPickerPreference_android_summary);
        if (pat != null) {
            this.summaryPattern = pat.trim();
        }
        a.recycle();
    }

    @Override
    protected void onClick() {
        String title = getTitle() != null ? getTitle().toString() : "";
        String unit = summaryPattern.replace("%s", "").trim();
        int step = (maxValue - minValue) >= 100 ? 50 : 1;
        int[] presets;
        if (maxValue == 600 && minValue == 0) {
            presets = new int[]{100, 300, 500, 600};
        } else if (maxValue == 10 && minValue == 1) {
            presets = new int[]{1, 2, 4, 6};
        } else {
            presets = null;
        }
        OpenUiSheet.showNumberStepper(getContext(), title, unit,
                getValue(), minValue, maxValue, step, presets, picked -> {
                    if (callChangeListener(picked)) {
                        updateSummary(picked);
                        setValue(picked);
                        Log.d(TAG, "number picked = " + picked);
                    }
                });
    }

    @Override
    protected Object onGetDefaultValue(TypedArray a, int index) {
        return a.getInt(index, this.minValue);
    }

    @Override
    protected void onSetInitialValue(boolean restorePersistedValue, Object defaultValue) {
        if (restorePersistedValue) {
            this.setValue(this.getPersistedInt(this.minValue));
        } else {
            int def = (Integer) defaultValue;
            this.setValue(def);
            if (def > this.maxValue) {
                Log.w(TAG, "default value is bigger than maxValue!");
            } else if (def < this.minValue) {
                Log.w(TAG, "default value is smaller than minValue!");
            }
        }
        this.updateSummary(this.getValue());
    }

    private void setValue(int value) {
        this.numValue = value;
        this.persistInt(this.numValue);
    }

    public int getValue() {
        return this.numValue;
    }

    private void updateSummary(int val) {
        this.setSummary(String.format(this.summaryPattern, Integer.toString(val)).trim());
    }
}