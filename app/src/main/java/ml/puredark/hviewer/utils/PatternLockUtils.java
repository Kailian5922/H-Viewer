/*
 * Copyright (c) 2015 Zhang Hai <Dreaming.in.Code.ZH@Gmail.com>
 * All Rights Reserved.
 */

package ml.puredark.hviewer.utils;

import android.content.Context;
import android.text.TextUtils;
import android.util.Base64;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.List;

import ml.puredark.hviewer.ui.fragments.LockMethodFragment;

public class PatternLockUtils {

    /**
     * Computes SHA-1 Base64 (NO_WRAP) of cell indices (0..8, row * 3 + col).
     * Byte-for-byte compatible with me.zhanghai.android.patternlock.PatternUtils.patternToSha1String.
     */
    public static String patternToSha1String(List<Integer> pattern) {
        if (pattern == null || pattern.isEmpty()) {
            return "";
        }
        byte[] bytes = new byte[pattern.size()];
        for (int i = 0; i < pattern.size(); i++) {
            Integer cell = pattern.get(i);
            bytes[i] = (byte) (cell != null ? cell.intValue() : 0);
        }
        try {
            byte[] digest = MessageDigest.getInstance("SHA-1").digest(bytes);
            return Base64.encodeToString(digest, Base64.NO_WRAP);
        } catch (NoSuchAlgorithmException e) {
            throw new RuntimeException(e);
        }
    }

    public static void setPattern(Context context, List<Integer> pattern) {
        SharedPreferencesUtil.saveData(context, LockMethodFragment.KEY_PREF_PATTERN_LOCK,
                patternToSha1String(pattern));
    }

    private static String getPatternSha1(Context context) {
        return (String) SharedPreferencesUtil.getData(context, LockMethodFragment.KEY_PREF_PATTERN_LOCK, "");
    }

    public static boolean hasPattern(Context context) {
        return !TextUtils.isEmpty(getPatternSha1(context));
    }

    public static boolean isPatternCorrect(Context context, List<Integer> pattern) {
        if (pattern == null || pattern.isEmpty()) {
            return false;
        }
        String saved = getPatternSha1(context);
        return !TextUtils.isEmpty(saved) && TextUtils.equals(patternToSha1String(pattern), saved);
    }

    public static void clearPattern(Context context) {
        SharedPreferencesUtil.deleteData(context, LockMethodFragment.KEY_PREF_PATTERN_LOCK);
    }
}
