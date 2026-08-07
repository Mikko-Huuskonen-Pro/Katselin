/* -*- Mode: Java; c-basic-offset: 4; tab-width: 4; indent-tabs-mode: nil; -*-
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

package org.servo.servoshell;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.AssetManager;
import android.system.ErrnoException;
import android.system.Os;
import android.util.Log;

import androidx.preference.PreferenceManager;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

/**
 * Extract Kotisatama bundled assets and configure environment before Servo init.
 */
public final class KotisatamaAssets {
    private static final String TAG = "KotisatamaAssets";
    private static final String ASSET_PREFIX = "kotisatama/";
    /** SharedPreferences key — matches SettingsActivity. */
    public static final String PREF_CONSENT_MODE = "consent_mode";
    public static final String PREF_CONSENT_VALUES = "consent_values";
    public static final String CONSENT_MODE_REQUIRED = "required";
    public static final String CONSENT_MODE_ALL = "all";
    public static final String CONSENT_MODE_CUSTOM = "custom";
    public static final String CONSENT_MODE_OFF = "off";
    public static final String[] CONSENT_CATEGORY_KEYS = {"A", "B", "D", "E", "F", "X"};

    private KotisatamaAssets() {}

    public static void prepare(Context context) {
        File base = new File(context.getFilesDir(), "kotisatama");
        if (!base.exists() && !base.mkdirs()) {
            Log.e(TAG, "Failed to create kotisatama data directory");
            return;
        }

        // Size-checked so APK updates replace stale whitelist (incl. cookieAutomation rules).
        File whitelist = extractAssetIfPresent(
                context,
                ASSET_PREFIX + "whitelist.json",
                new File(base, "whitelist.json"));
        File documents = extractAsset(context, ASSET_PREFIX + "documents.json", new File(base, "documents.json"));
        File indexDump = extractAssetIfPresent(context, ASSET_PREFIX + "index.dump", new File(base, "index.dump"));
        // Legacy glibc binary in assets — only used if jniLibs libmeilisearch.so is missing.
        File meilisearchAsset = extractAssetIfPresent(context, ASSET_PREFIX + "bin/meilisearch", new File(base, "bin/meilisearch"));
        // Consent-O-Matic standalone bundle (size-checked so APK updates replace stale copy).
        File consentScript = extractAssetIfPresent(
                context,
                ASSET_PREFIX + "consent-o-matic.js",
                new File(base, "consent-o-matic.js"));

        // servo:haku ym. — sama resource_protocol kuin desktopissa.
        File resourcesRoot = new File(base, "resources");
        extractAssetTree(context.getAssets(), ASSET_PREFIX + "resources", resourcesRoot);

        // KOTISATAMA-PATCH: wiki snapshots + profile whitelist exports — 维基快照与按配置文件的白名单导出。
        extractAssetTree(context.getAssets(), ASSET_PREFIX + "snapshots-full", new File(base, "snapshots-full"));
        extractAssetTree(context.getAssets(), ASSET_PREFIX + "snapshots-lapsi", new File(base, "snapshots-lapsi"));
        extractAssetIfPresent(context, ASSET_PREFIX + "hopeakettu-whitelist.json",
                new File(base, "hopeakettu-whitelist.json"));
        extractAssetIfPresent(context, ASSET_PREFIX + "lapsi-whitelist.json",
                new File(base, "lapsi-whitelist.json"));

        File dbDir = new File(base, "meilisearch-db");
        File dumpDir = new File(base, "meilisearch-dumps");
        File snapshotDir = new File(base, "meilisearch-snapshots");
        if (!dbDir.exists()) {
            dbDir.mkdirs();
        }
        if (!dumpDir.exists()) {
            dumpDir.mkdirs();
        }
        if (!snapshotDir.exists()) {
            snapshotDir.mkdirs();
        }

        // KOTISATAMA-PATCH: prefer NDK PIE in nativeLibraryDir (Android 10+ exec-safe) — 优先使用jniLibs中的可执行文件
        File meilisearchNative = new File(context.getApplicationInfo().nativeLibraryDir, "libmeilisearch.so");
        File meilisearch = meilisearchNative.isFile() ? meilisearchNative : meilisearchAsset;

        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(context);
        String consentMode = normalizeConsentMode(prefs.getString(PREF_CONSENT_MODE, CONSENT_MODE_REQUIRED));

        try {
            Os.setenv("KOTISATAMA_DATA_DIR", base.getAbsolutePath(), true);
            if (whitelist != null) {
                Os.setenv("KOTISATAMA_WHITELIST_PATH", whitelist.getAbsolutePath(), true);
            }
            if (documents != null) {
                Os.setenv("KOTISATAMA_SEARCH_DOCUMENTS", documents.getAbsolutePath(), true);
            }
            if (indexDump != null) {
                Os.setenv("KOTISATAMA_INDEX_DUMP", indexDump.getAbsolutePath(), true);
            }
            Os.setenv("KOTISATAMA_MEILISEARCH_DB", dbDir.getAbsolutePath(), true);
            Os.setenv("KOTISATAMA_MEILISEARCH_DUMP_DIR", dumpDir.getAbsolutePath(), true);
            Os.setenv("KOTISATAMA_MEILISEARCH_SNAPSHOT_DIR", snapshotDir.getAbsolutePath(), true);
            // Writable cwd required on Android (default "/" is read-only → os error 30).
            Os.setenv("KOTISATAMA_MEILISEARCH_CWD", base.getAbsolutePath(), true);
            if (new File(resourcesRoot, "resource_protocol/haku.html").exists()) {
                Os.setenv("KOTISATAMA_RESOURCES_DIR", resourcesRoot.getAbsolutePath(), true);
            } else {
                Log.w(TAG, "resource_protocol/haku.html missing — servo:haku will fail");
            }
            if (meilisearch != null) {
                if (meilisearch == meilisearchAsset) {
                    meilisearch.setExecutable(true, false);
                    Log.w(TAG, "Using legacy asset Meilisearch binary (prefer jniLibs libmeilisearch.so)");
                }
                Os.setenv("KOTISATAMA_MEILISEARCH_BIN", meilisearch.getAbsolutePath(), true);
                Log.i(TAG, "Meilisearch binary: " + meilisearch.getAbsolutePath());
            } else {
                Log.w(TAG, "Meilisearch binary not bundled — local search unavailable offline");
            }
            Os.setenv("KOTISATAMA_CONSENT_MODE", consentMode, true);
            if (!CONSENT_MODE_OFF.equals(consentMode)) {
                Os.setenv("KOTISATAMA_CONSENT_VALUES", consentValuesJson(prefs, consentMode), true);
            }
            if (consentScript != null && !CONSENT_MODE_OFF.equals(consentMode)) {
                Os.setenv("KOTISATAMA_CONSENT_SCRIPT", consentScript.getAbsolutePath(), true);
                Log.i(TAG, "Consent script: " + consentScript.getAbsolutePath() + " (mode=" + consentMode + ")");
            } else if (CONSENT_MODE_OFF.equals(consentMode)) {
                Log.i(TAG, "Consent-O-Matic disabled by preference");
            } else {
                Log.w(TAG, "Consent-O-Matic bundle not in assets — cookie automation unavailable");
            }
        } catch (ErrnoException e) {
            Log.e(TAG, "Failed to set Kotisatama environment variables", e);
        }
    }

    public static String normalizeConsentMode(String raw) {
        if (raw == null) {
            return CONSENT_MODE_REQUIRED;
        }
        switch (raw.toLowerCase()) {
            case CONSENT_MODE_ALL:
            case "accept_all":
                return CONSENT_MODE_ALL;
            case CONSENT_MODE_OFF:
            case "disabled":
            case "false":
            case "0":
                return CONSENT_MODE_OFF;
            case CONSENT_MODE_REQUIRED:
            case "necessary":
            case CONSENT_MODE_CUSTOM:
                return raw.toLowerCase().equals(CONSENT_MODE_CUSTOM)
                        ? CONSENT_MODE_CUSTOM
                        : CONSENT_MODE_REQUIRED;
            default:
                return CONSENT_MODE_REQUIRED;
        }
    }

    public static String consentValuesJson(SharedPreferences prefs, String consentMode) {
        String stored = prefs.getString(PREF_CONSENT_VALUES, null);
        if (stored != null && !stored.isEmpty()) {
            try {
                new JSONObject(stored);
                return stored;
            } catch (JSONException ignored) {
                Log.w(TAG, "Invalid consent_values JSON — using defaults");
            }
        }
        return defaultConsentValuesJson(CONSENT_MODE_ALL.equals(consentMode));
    }

    public static String defaultConsentValuesJson(boolean acceptAll) {
        try {
            JSONObject values = new JSONObject();
            for (String key : CONSENT_CATEGORY_KEYS) {
                values.put(key, acceptAll);
            }
            return values.toString();
        } catch (JSONException e) {
            return acceptAll
                    ? "{\"A\":true,\"B\":true,\"D\":true,\"E\":true,\"F\":true,\"X\":true}"
                    : "{\"A\":false,\"B\":false,\"D\":false,\"E\":false,\"F\":false,\"X\":false}";
        }
    }

    public static boolean[] readConsentCategoryValues(SharedPreferences prefs, String consentMode) {
        boolean[] result = new boolean[CONSENT_CATEGORY_KEYS.length];
        String stored = prefs.getString(PREF_CONSENT_VALUES, null);
        if (stored != null && !stored.isEmpty()) {
            try {
                JSONObject values = new JSONObject(stored);
                for (int i = 0; i < CONSENT_CATEGORY_KEYS.length; i++) {
                    result[i] = values.optBoolean(CONSENT_CATEGORY_KEYS[i], false);
                }
                return result;
            } catch (JSONException ignored) {
                Log.w(TAG, "Invalid consent_values JSON in preferences");
            }
        }
        boolean acceptAll = CONSENT_MODE_ALL.equals(consentMode);
        for (int i = 0; i < result.length; i++) {
            result[i] = acceptAll;
        }
        return result;
    }

    public static void saveConsentCategoryValues(
            SharedPreferences prefs,
            String consentMode,
            boolean[] categoryValues
    ) {
        try {
            JSONObject values = new JSONObject();
            for (int i = 0; i < CONSENT_CATEGORY_KEYS.length; i++) {
                values.put(CONSENT_CATEGORY_KEYS[i], categoryValues[i]);
            }
            prefs.edit()
                    .putString(PREF_CONSENT_MODE, consentMode)
                    .putString(PREF_CONSENT_VALUES, values.toString())
                    .apply();
        } catch (JSONException e) {
            Log.e(TAG, "Failed to save consent category values", e);
        }
    }

    private static File extractAsset(Context context, String assetPath, File dest) {
        if (dest.exists() && dest.length() > 0) {
            return dest;
        }
        File parent = dest.getParentFile();
        if (parent != null && !parent.exists()) {
            parent.mkdirs();
        }
        if (copyAsset(context.getAssets(), assetPath, dest)) {
            return dest;
        }
        Log.w(TAG, "Missing required asset: " + assetPath);
        return null;
    }

    private static File extractAssetIfPresent(Context context, String assetPath, File dest) {
        if (dest.exists() && dest.length() > 0 && assetSizeMatches(context.getAssets(), assetPath, dest)) {
            return dest;
        }
        // Stale or wrong-arch binary from a previous install — re-extract.
        File parent = dest.getParentFile();
        if (parent != null && !parent.exists()) {
            parent.mkdirs();
        }
        if (copyAsset(context.getAssets(), assetPath, dest)) {
            return dest;
        }
        return null;
    }

    private static boolean assetSizeMatches(AssetManager assets, String assetPath, File dest) {
        try (InputStream in = assets.open(assetPath)) {
            long expected = 0;
            byte[] buffer = new byte[8192];
            int read;
            while ((read = in.read(buffer)) != -1) {
                expected += read;
            }
            return expected == dest.length();
        } catch (IOException e) {
            return true;
        }
    }

    /** Copy an asset directory tree (overwrites files so APK updates apply). */
    private static void extractAssetTree(AssetManager assets, String assetPath, File destDir) {
        try {
            String[] children = assets.list(assetPath);
            if (children == null || children.length == 0) {
                return;
            }
            if (!destDir.exists() && !destDir.mkdirs()) {
                Log.e(TAG, "Failed to create " + destDir.getAbsolutePath());
                return;
            }
            for (String child : children) {
                String childAsset = assetPath + "/" + child;
                File childDest = new File(destDir, child);
                String[] grandchildren = assets.list(childAsset);
                if (grandchildren != null && grandchildren.length > 0) {
                    extractAssetTree(assets, childAsset, childDest);
                } else {
                    File parent = childDest.getParentFile();
                    if (parent != null && !parent.exists()) {
                        parent.mkdirs();
                    }
                    if (!copyAsset(assets, childAsset, childDest)) {
                        Log.w(TAG, "Failed to copy asset file: " + childAsset);
                    }
                }
            }
        } catch (IOException e) {
            Log.e(TAG, "Failed to extract asset tree: " + assetPath, e);
        }
    }

    private static boolean copyAsset(AssetManager assets, String assetPath, File dest) {
        try (InputStream in = assets.open(assetPath);
             OutputStream out = new FileOutputStream(dest)) {
            byte[] buffer = new byte[8192];
            int read;
            while ((read = in.read(buffer)) != -1) {
                out.write(buffer, 0, read);
            }
            return true;
        } catch (IOException e) {
            return false;
        }
    }
}
