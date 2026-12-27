package ml.puredark.hviewer.ui.preferences;

import android.app.Activity;
import android.database.DataSetObserver;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.preference.CheckBoxPreference;
import android.preference.ListPreference;
import android.preference.Preference;
import android.preference.PreferenceCategory;
import android.preference.PreferenceFragment;
import android.preference.PreferenceGroup;
import android.preference.SwitchPreference;
import android.preference.TwoStatePreference;
import android.support.v4.content.ContextCompat;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.OvershootInterpolator;
import android.widget.AbsListView;
import android.widget.ListAdapter;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.WrapperListAdapter;

import ml.puredark.hviewer.R;

/**
 * Material 3 Expressive + open-ui segmented settings engine:
 * - Zero-inset segmented backgrounds on R.id.pref_card_inner for pixel-uniform margins & gaps
 * - Right-aligned tonal value pills for concise picker/status summaries
 * - Destructive red accent on reset/clear actions
 * - Shared expressive display headers & scroll-linked toolbar title fade for all secondary menus
 */
public final class PreferenceCardHelper {

    private PreferenceCardHelper() {
    }

    /** Explicitly assign M3E layouts so Android 14-17/OEM themes cannot fall back to stock rows. */
    public static void applyLayouts(PreferenceGroup group) {
        if (group == null) return;
        for (int i = 0; i < group.getPreferenceCount(); i++) {
            Preference pref = group.getPreference(i);
            if (pref instanceof PreferenceCategory) {
                pref.setLayoutResource(R.layout.pref_category);
                applyLayouts((PreferenceGroup) pref);
            } else {
                pref.setLayoutResource(R.layout.pref_item);
                if (pref instanceof SwitchPreference) {
                    pref.setWidgetLayoutResource(R.layout.pref_widget_switch);
                } else if (pref instanceof CheckBoxPreference) {
                    pref.setWidgetLayoutResource(R.layout.pref_widget_checkbox);
                } else {
                    pref.setWidgetLayoutResource(0);
                }
                if (pref instanceof PreferenceGroup) {
                    applyLayouts((PreferenceGroup) pref);
                }
            }
        }
    }

    public static void apply(PreferenceFragment fragment) {
        apply(fragment, null);
    }

    /** Apply segmented cards + expressive display header + scroll-linked toolbar fade for sub-pages. */
    public static void applySubPage(PreferenceFragment fragment, String title, String subtitle) {
        Activity act = fragment.getActivity();
        if (act == null) return;
        View header = LayoutInflater.from(act).inflate(R.layout.view_subpage_header, null, false);
        TextView titleTv = (TextView) header.findViewById(R.id.tv_subpage_title);
        TextView subTv = (TextView) header.findViewById(R.id.tv_subpage_subtitle);
        if (titleTv != null) titleTv.setText(title);
        if (subTv != null) {
            if (TextUtils.isEmpty(subtitle)) {
                subTv.setVisibility(View.GONE);
            } else {
                subTv.setText(subtitle);
            }
        }
        apply(fragment, header);
        bindScrollTitleFade(fragment, title);
    }

    /** Bind smooth toolbar title reveal as the large display title scrolls off screen. */
    public static void bindScrollTitleFade(PreferenceFragment fragment, String toolbarTitleText) {
        Activity act = fragment.getActivity();
        if (act == null || fragment.getView() == null) return;
        final TextView toolbarTitle = (TextView) act.findViewById(R.id.tv_title);
        final ListView lv = (ListView) fragment.getView().findViewById(android.R.id.list);
        if (toolbarTitle == null || lv == null) return;
        toolbarTitle.setText(toolbarTitleText);
        toolbarTitle.setAlpha(0f);
        final float fadeDist = 52f * fragment.getResources().getDisplayMetrics().density;
        lv.setOnScrollListener(new AbsListView.OnScrollListener() {
            @Override
            public void onScrollStateChanged(AbsListView view, int scrollState) {}

            @Override
            public void onScroll(AbsListView view, int firstVisibleItem,
                                 int visibleItemCount, int totalItemCount) {
                if (firstVisibleItem > 0) {
                    toolbarTitle.setAlpha(1f);
                } else if (view.getChildCount() > 0) {
                    float scrolled = -view.getChildAt(0).getTop();
                    float alpha = Math.max(0f, Math.min(1f, scrolled / fadeDist));
                    toolbarTitle.setAlpha(alpha);
                }
            }
        });
    }

    public static void apply(PreferenceFragment fragment, View headerView) {
        if (fragment.getPreferenceScreen() != null) {
            applyLayouts(fragment.getPreferenceScreen());
        }
        if (fragment.getView() == null) {
            return;
        }
        ListView listView = (ListView) fragment.getView().findViewById(android.R.id.list);
        if (listView == null) {
            return;
        }
        float density = fragment.getResources().getDisplayMetrics().density;
        listView.setBackgroundColor(ContextCompat.getColor(fragment.getActivity(), R.color.m3e_surface));
        listView.setDivider(null);
        listView.setDividerHeight(0);
        listView.setSelector(new ColorDrawable(Color.TRANSPARENT));
        listView.setClipToPadding(false);
        listView.setPadding(listView.getPaddingLeft(), 0,
                listView.getPaddingRight(), (int) (36 * density));

        ListAdapter adapter = listView.getAdapter();
        if (adapter == null) {
            return;
        }
        if (adapter instanceof WrapperListAdapter) {
            ListAdapter inner = ((WrapperListAdapter) adapter).getWrappedAdapter();
            if (inner instanceof CardAdapter) {
                return;
            }
            adapter = inner;
        }
        if (!(adapter instanceof CardAdapter)) {
            if (headerView != null && listView.getHeaderViewsCount() == 0) {
                listView.setAdapter(null);
                listView.addHeaderView(headerView, null, false);
            }
            listView.setAdapter(new CardAdapter(adapter));
        }
    }

    /** Attach gentle open-ui style tactile press scale to a card or pill view. */
    public static void attachPressFeedback(View view) {
        if (Boolean.TRUE.equals(view.getTag(R.id.pref_card_inner))) {
            return;
        }
        view.setTag(R.id.pref_card_inner, Boolean.TRUE);
        view.setOnTouchListener((v, event) -> {
            int action = event.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                v.animate().scaleX(0.985f).scaleY(0.985f).setDuration(85).start();
            } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                v.animate().scaleX(1f).scaleY(1f).setDuration(170)
                        .setInterpolator(new OvershootInterpolator(1.1f)).start();
            }
            return false;
        });
    }

    /** Whether a preference's concise summary should render as a right-side tonal pill badge. */
    private static boolean shouldShowValuePill(Preference pref, CharSequence summary) {
        if (pref == null || TextUtils.isEmpty(summary)) return false;
        String s = summary.toString().trim();
        if (s.isEmpty() || s.length() > 14) return false;
        if (pref instanceof ListPreference || pref instanceof NumberPickerPreference) return true;
        String key = pref.getKey();
        if (key == null) return false;
        return "pref_cache_clean".equals(key)
                || "pref_lock_methods_detail".equals(key)
                || "pref_about_version".equals(key)
                || "pref_pattern_lock".equals(key)
                || "pref_pin_lock".equals(key)
                || "pref_proxy_server".equals(key);
    }

    private static class CardAdapter implements WrapperListAdapter {

        private final ListAdapter wrapped;

        CardAdapter(ListAdapter wrapped) {
            this.wrapped = wrapped;
        }

        @Override
        public ListAdapter getWrappedAdapter() {
            return wrapped;
        }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            View view = wrapped.getView(position, convertView, parent);
            Object item = wrapped.getItem(position);
            if (item instanceof PreferenceCategory) {
                view.setBackgroundColor(Color.TRANSPARENT);
                view.setScaleX(1f);
                view.setScaleY(1f);
                view.setOnTouchListener(null);
                return view;
            }
            boolean firstInGroup = position == 0
                    || wrapped.getItem(position - 1) instanceof PreferenceCategory;
            boolean lastInGroup = position == wrapped.getCount() - 1
                    || wrapped.getItem(position + 1) instanceof PreferenceCategory;
            int background;
            if (firstInGroup && lastInGroup) {
                background = R.drawable.bg_pref_group_single;
            } else if (firstInGroup) {
                background = R.drawable.bg_pref_group_top;
            } else if (lastInGroup) {
                background = R.drawable.bg_pref_group_bottom;
            } else {
                background = R.drawable.bg_pref_group_middle;
            }
            View cardInner = view.findViewById(R.id.pref_card_inner);
            if (cardInner != null) {
                view.setBackgroundColor(Color.TRANSPARENT);
                cardInner.setBackgroundResource(background);
            } else {
                view.setBackgroundResource(background);
            }
            attachPressFeedback(view);

            Preference pref = (item instanceof Preference) ? (Preference) item : null;
            boolean isToggle = item instanceof TwoStatePreference;
            boolean enabled = pref == null || pref.isEnabled();
            if (cardInner != null) {
                cardInner.setAlpha(enabled ? 1f : 0.48f);
            }

            // Destructive row emphasis (e.g. Clear lock methods)
            TextView titleTv = (TextView) view.findViewById(android.R.id.title);
            if (titleTv != null && pref != null) {
                boolean isDanger = "pref_clear_lock_methods".equals(pref.getKey());
                titleTv.setTextColor(isDanger ? 0xFFDC2626
                        : ContextCompat.getColor(view.getContext(), R.color.m3e_on_surface));
            }

            // Right-side tonal value pill for concise picker/status summaries
            TextView pill = (TextView) view.findViewById(R.id.pref_value_pill);
            TextView summaryTv = (TextView) view.findViewById(android.R.id.summary);
            if (pill != null && pref != null) {
                CharSequence summary = pref.getSummary();
                if (!isToggle && shouldShowValuePill(pref, summary)) {
                    String pillText = summary.toString().trim();
                    if (pillText.startsWith("已使用 ")) {
                        pillText = pillText.substring(4);
                    }
                    pill.setText(pillText);
                    pill.setVisibility(View.VISIBLE);
                    if (summaryTv != null) {
                        summaryTv.setVisibility(View.GONE);
                    }
                } else {
                    pill.setVisibility(View.GONE);
                    if (summaryTv != null && !TextUtils.isEmpty(summary)) {
                        summaryTv.setVisibility(View.VISIBLE);
                    }
                }
            }

            // Trailing chevron for clickable non-toggle rows
            View chevron = view.findViewById(R.id.pref_chevron);
            if (chevron != null) {
                boolean selectable = pref == null || pref.isSelectable();
                chevron.setVisibility(!isToggle && selectable ? View.VISIBLE : View.GONE);
            }

            return view;
        }

        @Override
        public boolean areAllItemsEnabled() {
            return wrapped.areAllItemsEnabled();
        }

        @Override
        public boolean isEnabled(int position) {
            return wrapped.isEnabled(position);
        }

        @Override
        public void registerDataSetObserver(DataSetObserver observer) {
            wrapped.registerDataSetObserver(observer);
        }

        @Override
        public void unregisterDataSetObserver(DataSetObserver observer) {
            wrapped.unregisterDataSetObserver(observer);
        }

        @Override
        public int getCount() {
            return wrapped.getCount();
        }

        @Override
        public Object getItem(int position) {
            return wrapped.getItem(position);
        }

        @Override
        public long getItemId(int position) {
            return wrapped.getItemId(position);
        }

        @Override
        public boolean hasStableIds() {
            return wrapped.hasStableIds();
        }

        @Override
        public int getItemViewType(int position) {
            return wrapped.getItemViewType(position);
        }

        @Override
        public int getViewTypeCount() {
            return wrapped.getViewTypeCount();
        }

        @Override
        public boolean isEmpty() {
            return wrapped.isEmpty();
        }
    }
}
