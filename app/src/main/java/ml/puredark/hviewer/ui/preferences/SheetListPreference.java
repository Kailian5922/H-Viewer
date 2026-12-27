package ml.puredark.hviewer.ui.preferences;

import android.content.Context;
import android.preference.ListPreference;
import android.util.AttributeSet;

/**
 * Drop-in replacement for framework ListPreference that presents a
 * Family-inspired floating option sheet instead of a legacy AlertDialog.
 */
public class SheetListPreference extends ListPreference {

    public SheetListPreference(Context context, AttributeSet attrs, int defStyleAttr, int defStyleRes) {
        super(context, attrs, defStyleAttr, defStyleRes);
    }

    public SheetListPreference(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
    }

    public SheetListPreference(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    public SheetListPreference(Context context) {
        super(context);
    }

    @Override
    protected void onClick() {
        CharSequence[] entries = getEntries();
        CharSequence[] values = getEntryValues();
        if (entries == null || values == null || entries.length == 0) {
            super.onClick();
            return;
        }
        String title = getDialogTitle() != null ? getDialogTitle().toString()
                : (getTitle() != null ? getTitle().toString() : "");
        int current = findIndexOfValue(getValue());
        OpenUiSheet.showOptions(getContext(), title, entries, current, idx -> {
            if (idx >= 0 && idx < values.length) {
                String val = values[idx].toString();
                if (callChangeListener(val)) {
                    setValue(val);
                }
            }
        });
    }
}
