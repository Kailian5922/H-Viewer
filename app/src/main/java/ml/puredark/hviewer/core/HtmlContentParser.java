package ml.puredark.hviewer.core;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.text.Html;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.style.ClickableSpan;
import android.text.style.URLSpan;
import android.view.View;

import ml.puredark.hviewer.utils.RegexValidateUtil;

/**
 * Created by PureDark on 2016/10/23.
 */

public class HtmlContentParser {

    public static CharSequence getClickableHtml(Context context, String html, String sourceUrl, Html.ImageGetter imageGetter) {
        return getClickableHtml(context, html, sourceUrl, imageGetter, null);
    }

    public static CharSequence getClickableHtml(Context context, String html, String sourceUrl, Html.ImageGetter imageGetter, Html.TagHandler tagHandler) {
        if (TextUtils.isEmpty(html)) {
            return "";
        }
        Spanned spannedHtml = Html.fromHtml(html, Html.FROM_HTML_MODE_LEGACY, imageGetter, tagHandler);
        SpannableStringBuilder clickableHtmlBuilder = new SpannableStringBuilder(spannedHtml);
        URLSpan[] urls = clickableHtmlBuilder.getSpans(0, spannedHtml.length(), URLSpan.class);
        for (final URLSpan span : urls) {
            setLinkClickable(context, clickableHtmlBuilder, span, sourceUrl);
        }
        return clickableHtmlBuilder;
    }

    private static void setLinkClickable(Context context, final SpannableStringBuilder clickableHtmlBuilder,
                                         final URLSpan urlSpan, String sourceUrl) {
        int start = clickableHtmlBuilder.getSpanStart(urlSpan);
        int end = clickableHtmlBuilder.getSpanEnd(urlSpan);
        int flags = clickableHtmlBuilder.getSpanFlags(urlSpan);
        clickableHtmlBuilder.removeSpan(urlSpan);
        if (start < 0 || end < start) return;
        ClickableSpan clickableSpan = new ClickableSpan() {
            @Override
            public void onClick(View view) {
                Context launchCtx = context != null ? context : view.getContext();
                if (launchCtx == null) return;
                String url = urlSpan.getURL();
                url = TextUtils.isEmpty(url) ? "" : RegexValidateUtil.getAbsoluteUrlFromRelative(url, sourceUrl);
                if (TextUtils.isEmpty(url)) return;
                Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
                if (!(launchCtx instanceof Activity)) {
                    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                }
                try {
                    launchCtx.startActivity(intent);
                } catch (ActivityNotFoundException ignored) {
                }
            }
        };
        clickableHtmlBuilder.setSpan(clickableSpan, start, end, flags);
    }
}
