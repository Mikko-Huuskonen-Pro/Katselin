/* -*- Mode: Java; c-basic-offset: 4; tab-width: 4; indent-tabs-mode: nil; -*-
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

package org.servo.servoshell;

import android.content.Context;
import android.content.res.AssetManager;
import android.system.ErrnoException;
import android.system.Os;
import android.util.Log;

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

    private KotisatamaAssets() {}

    public static void prepare(Context context) {
        File base = new File(context.getFilesDir(), "kotisatama");
        if (!base.exists() && !base.mkdirs()) {
            Log.e(TAG, "Failed to create kotisatama data directory");
            return;
        }

        File whitelist = extractAsset(context, ASSET_PREFIX + "whitelist.json", new File(base, "whitelist.json"));
        File documents = extractAsset(context, ASSET_PREFIX + "documents.json", new File(base, "documents.json"));
        File indexDump = extractAssetIfPresent(context, ASSET_PREFIX + "index.dump", new File(base, "index.dump"));
        // Legacy glibc binary in assets — only used if jniLibs libmeilisearch.so is missing.
        File meilisearchAsset = extractAssetIfPresent(context, ASSET_PREFIX + "bin/meilisearch", new File(base, "bin/meilisearch"));

        // servo:haku ym. — sama resource_protocol kuin desktopissa.
        File resourcesRoot = new File(base, "resources");
        extractAssetTree(context.getAssets(), ASSET_PREFIX + "resources", resourcesRoot);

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
        } catch (ErrnoException e) {
            Log.e(TAG, "Failed to set Kotisatama environment variables", e);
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
