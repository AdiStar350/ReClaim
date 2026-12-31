package com.example.reclaimbackend.service;

import com.example.reclaimbackend.model.Item;
import com.example.reclaimbackend.model.PendingRegistration;
import com.example.reclaimbackend.model.User;
import com.google.cloud.storage.Blob;
import com.google.cloud.storage.Bucket;
import com.google.firebase.FirebaseApp;
import com.google.firebase.cloud.StorageClient;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Deletes ReClaim images from storage. The app cannot delete them itself,
 * so this runs when a photo is replaced or its report or account is deleted.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class FirebaseStorageService {

    static final String PRIMARY_BUCKET = "reclaim-5b4fd.firebasestorage.app";
    static final String LEGACY_BUCKET = "reclaim-5b4fd.appspot.com";

    private static final Pattern FIREBASE_DOWNLOAD = Pattern.compile(
            "^https://firebasestorage\\.googleapis\\.com/v0/b/([^/]+)/o/([^?]+)",
            Pattern.CASE_INSENSITIVE);

    private final MongoTemplate mongoTemplate;

    /**
     * Deletes {@code previousUrl} when it is being replaced.
     * Skips blank, same, or non-Firebase links, and photos that any other
     * record still uses, so nobody can delete someone else's photo. Throws if delete fails
     * for a reason other than the file already being gone.
     *
     * @param recordId the item or user whose photo is changing
     */
    public void deleteReplacedImage(String previousUrl, String newUrl, String recordId) {
        String previous = blankToNull(previousUrl);
        String next = blankToNull(newUrl);
        if (previous == null || previous.equals(next)) {
            return;
        }
        deleteStoredImage(previous, recordId);
    }

    /**
     * Deletes the photo of a record that was just removed. The record is already
     * gone, so a failure is only logged.
     *
     * @param recordId the item or user that was deleted
     */
    public void deleteUnusedImage(String url, String recordId) {
        try {
            deleteStoredImage(url, recordId);
        } catch (Exception e) {
            log.warn("Could not delete the photo of removed record {}: {}",
                    recordId, e.getMessage());
        }
    }

    private void deleteStoredImage(String downloadUrl, String recordId) {
        String url = blankToNull(downloadUrl);
        if (url == null) {
            return;
        }
        StorageLocation location = parse(url);
        if (location == null) {
            log.debug("Skipping storage delete for non-Firebase URL");
            return;
        }
        if (!isAppObject(location.objectPath)) {
            log.warn("Refusing to delete storage path outside items/profiles: {}",
                    location.objectPath);
            return;
        }
        if (isUsedElsewhere(location.objectPath, recordId)) {
            log.warn("Keeping {}; another record still uses it", location.objectPath);
            return;
        }
        if (FirebaseApp.getApps().isEmpty()) {
            log.warn("Firebase Admin is not initialized; cannot delete {}",
                    location.objectPath);
            return;
        }

        Exception lastError = null;
        for (String bucketName : candidateBuckets(location.bucket)) {
            try {
                if (deleteFromBucket(bucketName, location.objectPath)) {
                    log.info("Deleted Storage object gs://{}/{}",
                            bucketName, location.objectPath);
                    return;
                }
            } catch (Exception e) {
                lastError = e;
                log.warn("Storage delete failed gs://{}/{}: {}",
                        bucketName, location.objectPath, e.getMessage());
            }
        }

        if (lastError != null) {
            // 500, not 502, so the app does not read this as the server being down.
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR,
                    "Could not delete the previous image from storage", lastError);
        }
        log.info("Storage object already absent for {}", location.objectPath);
    }

    /**
     * True if any record other than {@code recordId} points at this photo.
     * Matches on the file name (a random UUID), since the same photo can have
     * several valid links.
     */
    private boolean isUsedElsewhere(String objectPath, String recordId) {
        String fileName = objectPath.substring(objectPath.lastIndexOf('/') + 1);
        if (fileName.isBlank()) {
            return true;
        }
        return pointsAt(Item.class, "imageUrl", fileName, recordId)
                || pointsAt(User.class, "profilePictureUrl", fileName, recordId)
                || pointsAt(PendingRegistration.class, "profilePictureUrl", fileName, recordId);
    }

    private boolean pointsAt(Class<?> type, String field, String fileName, String recordId) {
        return mongoTemplate.exists(new Query(new Criteria().andOperator(
                Criteria.where(field).regex(Pattern.quote(fileName)),
                Criteria.where("id").ne(recordId))), type);
    }

    private boolean deleteFromBucket(String bucketName, String objectPath) {
        Bucket bucket = StorageClient.getInstance().bucket(bucketName);
        Blob blob = bucket.get(objectPath);
        if (blob == null) {
            return false;
        }
        return blob.delete();
    }

    static StorageLocation parse(String url) {
        if (url == null || url.isBlank()) {
            return null;
        }
        Matcher firebase = FIREBASE_DOWNLOAD.matcher(url.trim());
        if (firebase.find()) {
            String path = URLDecoder.decode(firebase.group(2), StandardCharsets.UTF_8);
            return location(firebase.group(1), path);
        }
        try {
            URI uri = URI.create(url.trim());
            String host = uri.getHost();
            String path = uri.getPath();
            if (host == null || path == null) {
                return null;
            }
            if ("storage.googleapis.com".equalsIgnoreCase(host)) {
                String stripped = stripLeadingSlash(path);
                int slash = stripped.indexOf('/');
                if (slash <= 0) {
                    return null;
                }
                return location(stripped.substring(0, slash), stripped.substring(slash + 1));
            }
            if (host.toLowerCase(Locale.ROOT).endsWith(".firebasestorage.app")
                    || host.toLowerCase(Locale.ROOT).endsWith(".appspot.com")) {
                return location(host, stripLeadingSlash(path));
            }
        } catch (IllegalArgumentException ignored) {
            return null;
        }
        return null;
    }

    private static StorageLocation location(String bucket, String objectPath) {
        String path = stripLeadingSlash(objectPath);
        if (path.contains("..")) {
            return null;
        }
        return new StorageLocation(bucket, path);
    }

    private static Set<String> candidateBuckets(String parsedBucket) {
        LinkedHashSet<String> buckets = new LinkedHashSet<>();
        if (parsedBucket != null && !parsedBucket.isBlank()) {
            buckets.add(parsedBucket);
        }
        buckets.add(PRIMARY_BUCKET);
        buckets.add(LEGACY_BUCKET);
        return buckets;
    }

    private static boolean isAppObject(String objectPath) {
        return objectPath.startsWith("items/") || objectPath.startsWith("profiles/");
    }

    private static String stripLeadingSlash(String path) {
        if (path == null) {
            return "";
        }
        return path.startsWith("/") ? path.substring(1) : path;
    }

    private static String blankToNull(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }

    record StorageLocation(String bucket, String objectPath) {
    }
}
