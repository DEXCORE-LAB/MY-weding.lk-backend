package com.startmywedding.common.storage;

import java.util.UUID;
import java.util.regex.Pattern;

// Builds and checks keys like gallery/<uuid>.jpg
public final class StorageKeys {

    // e.g. gallery or vendors/12/images
    private static final Pattern FOLDER = Pattern.compile("^[a-z0-9-]+(/[a-z0-9-]+)*$");
    // folder/<uuid>.ext
    private static final Pattern KEY = Pattern.compile(
            "^[a-z0-9-]+(/[a-z0-9-]+)*/[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\\.[a-z0-9]{1,5}$");
    private static final int MAX_FOLDER_LENGTH = 100;

    private StorageKeys() {
    }

    static String newKey(String folder, AllowedFileType type) {
        checkFolder(folder);
        return folder + "/" + UUID.randomUUID() + type.extension();
    }

    // Folder is set in code, so a bad one is a bug
    static void checkFolder(String folder) {
        if (folder == null || folder.length() > MAX_FOLDER_LENGTH || !FOLDER.matcher(folder).matches()) {
            throw new IllegalArgumentException("Invalid storage folder: " + folder);
        }
    }

    // Same for keys from our DB
    static void checkKey(String key) {
        if (key == null || !KEY.matcher(key).matches()) {
            throw new IllegalArgumentException("Invalid storage key: " + key);
        }
    }
}
