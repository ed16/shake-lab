package com.shakelab.app;

import android.annotation.SuppressLint;
import android.annotation.TargetApi;
import android.app.PendingIntent;
import android.app.job.JobParameters;
import android.app.job.JobService;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageInstaller;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.net.Network;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InterruptedIOException;
import java.io.OutputStream;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.DigestOutputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.net.ssl.HttpsURLConnection;

/** Checks the family release channel and leaves install timing to Android. */
// Only scheduled by FamilyUpdates.supported() on API 34+; no annotation dependency.
@TargetApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
@SuppressLint("UseRequiresApi")
public final class FamilyUpdateJob extends JobService {
    private static final String LOG_TAG = "ShakeLabUpdate";
    private static final String RELEASE_API =
            "https://api.github.com/repos/ed16/shake-lab/releases?per_page=10";
    private static final String DOWNLOAD_BASE = "https://github.com/ed16/shake-lab/releases/download/";
    private static final Set<String> DOWNLOAD_HOSTS = Set.of(
            "github.com", "release-assets.githubusercontent.com", "objects.githubusercontent.com");
    private static final int MAX_FEED_BYTES = 512 * 1024;
    private static final int MAX_APK_BYTES = 8 * 1024 * 1024;
    private static final Pattern TAG = Pattern.compile("v(0|[1-9][0-9]{0,4})\\.(0|[1-9][0-9]{0,4})\\.(0|[1-9][0-9]{0,4})");
    private final Handler main = new Handler(Looper.getMainLooper());
    private Thread worker;

    @Override public boolean onStartJob(JobParameters params) {
        if (!FamilyUpdates.enabled(this) || !getPackageManager().canRequestPackageInstalls()
                || params.getNetwork() == null) return false;
        worker = new Thread(() -> {
            Thread current = Thread.currentThread();
            try {
                checkForUpdate(params.getNetwork());
            } catch (InterruptedIOException ignored) {
                // JobScheduler stopped this run.
            } catch (IOException | JSONException | PackageManager.NameNotFoundException
                     | NoSuchAlgorithmException | IllegalStateException | SecurityException error) {
                Log.w(LOG_TAG, "Update check could not complete", error);
            } finally {
                main.post(() -> {
                    if (worker == current) {
                        worker = null;
                        jobFinished(params, false);
                    }
                });
            }
        }, "shake-lab-update");
        worker.start();
        return true;
    }

    @Override public boolean onStopJob(JobParameters params) {
        if (worker != null) {
            worker.interrupt();
            worker = null;
        }
        return FamilyUpdates.enabled(this);
    }

    private void checkForUpdate(Network network) throws IOException, JSONException,
            PackageManager.NameNotFoundException, NoSuchAlgorithmException {
        PackageManager manager = getPackageManager();
        PackageInstaller installer = manager.getPackageInstaller();
        if (!installer.getMySessions().isEmpty()) return;
        PackageInfo installed = manager.getPackageInfo(getPackageName(), 0);
        Release release = newestRelease(network, installed.versionName);
        if (release == null || release.tag.equals(FamilyUpdates.confirmationTag(this))) return;

        File apk = File.createTempFile("family-update-", ".apk", getCacheDir());
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            HttpsURLConnection download = open(network, release.url, DOWNLOAD_HOSTS);
            try (InputStream input = download.getInputStream();
                 OutputStream output = new DigestOutputStream(Files.newOutputStream(apk.toPath()), digest)) {
                if (transfer(input, output, release.size) != release.size) {
                    throw new IOException("Unexpected APK length");
                }
            } finally {
                download.disconnect();
            }
            if (!release.sha256.equals(hex(digest.digest()))) {
                throw new IOException("APK checksum does not match the release");
            }
            verifyApk(manager, installed, release, apk);
            install(installer, release, apk);
        } finally {
            Files.deleteIfExists(apk.toPath());
        }
    }

    private void verifyApk(PackageManager manager, PackageInfo installed, Release release, File apk)
            throws IOException, NoSuchAlgorithmException {
        PackageInfo candidate = manager.getPackageArchiveInfo(apk.getAbsolutePath(),
                PackageManager.GET_SIGNING_CERTIFICATES);
        if (candidate == null || !getPackageName().equals(candidate.packageName)
                || candidate.getLongVersionCode() <= installed.getLongVersionCode()
                || !release.tag.substring(1).equals(candidate.versionName)
                || candidate.applicationInfo == null
                || candidate.applicationInfo.minSdkVersion > Build.VERSION.SDK_INT
                || (candidate.applicationInfo.flags & ApplicationInfo.FLAG_DEBUGGABLE) != 0
                || candidate.signingInfo == null) {
            throw new IOException("APK identity or version does not match the family release");
        }
        Signature[] signers = candidate.signingInfo.getApkContentsSigners();
        if (signers == null || signers.length != 1 || !FamilyUpdates.SIGNER.equals(
                hex(MessageDigest.getInstance("SHA-256").digest(signers[0].toByteArray())))) {
            throw new IOException("APK signer does not match the family release");
        }
    }

    private void install(PackageInstaller installer, Release release, File apk) throws IOException {
        PackageInstaller.SessionParams params = new PackageInstaller.SessionParams(
                PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        params.setAppPackageName(getPackageName());
        params.setSize(release.size);
        params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED);
        int sessionId = installer.createSession(params);
        boolean handedOff = false;
        try (PackageInstaller.Session session = installer.openSession(sessionId)) {
            try (InputStream input = Files.newInputStream(apk.toPath());
                 OutputStream output = session.openWrite("base.apk", 0, release.size)) {
                if (transfer(input, output, release.size) != release.size) {
                    throw new IOException("Staged APK is incomplete");
                }
                session.fsync(output);
            }
            synchronized (FamilyUpdates.class) {
                checkInterrupted();
                if (!FamilyUpdates.enabled(this) || !getPackageManager().canRequestPackageInstalls()) return;
                Intent result = new Intent(this, FamilyUpdateResult.class)
                        .putExtra(FamilyUpdates.EXTRA_TAG, release.tag)
                        .putExtra(FamilyUpdates.EXTRA_SESSION, sessionId);
                PendingIntent callback = PendingIntent.getBroadcast(
                        this, sessionId, result, PendingIntent.FLAG_MUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
                PackageInstaller.InstallConstraints constraints =
                        new PackageInstaller.InstallConstraints.Builder()
                                .setAppNotForegroundRequired()
                                .setAppNotInteractingRequired()
                                .build();
                installer.commitSessionAfterInstallConstraintsAreMet(
                        sessionId, callback.getIntentSender(), constraints, TimeUnit.HOURS.toMillis(1));
                handedOff = true;
            }
        } finally {
            if (!handedOff) FamilyUpdates.abandon(installer, sessionId);
        }
    }

    private static Release newestRelease(Network network, String installedVersion)
            throws IOException, JSONException {
        HttpsURLConnection feed = open(network, new URL(RELEASE_API), Set.of("api.github.com"));
        JSONArray releases;
        try (InputStream input = feed.getInputStream(); ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            transfer(input, output, MAX_FEED_BYTES);
            releases = new JSONArray(output.toString(StandardCharsets.UTF_8.name()));
        } finally {
            feed.disconnect();
        }
        return selectRelease(releases, installedVersion);
    }

    static Release selectRelease(JSONArray releases, String installedVersion) throws IOException, JSONException {
        long version = tagVersion("v" + installedVersion);
        if (version < 0) throw new IOException("Installed family version has an unexpected format");
        JSONObject newest = null;
        String newestTag = "";
        for (int i = 0; i < releases.length(); i++) {
            JSONObject release = releases.getJSONObject(i);
            String tag = release.optString("tag_name");
            long candidate = tagVersion(tag);
            if (release.optBoolean("draft", true) || candidate <= version) continue;
            JSONArray assets = release.getJSONArray("assets");
            String file = "shake-lab-" + tag.substring(1) + "-family.apk";
            for (int j = 0; j < assets.length(); j++) {
                JSONObject asset = assets.getJSONObject(j);
                if (!file.equals(asset.optString("name"))) continue;
                newest = asset;
                newestTag = tag;
                version = candidate;
                break;
            }
        }
        if (newest == null) return null;
        String expectedUrl = DOWNLOAD_BASE + newestTag + "/shake-lab-" + newestTag.substring(1) + "-family.apk";
        long size = newest.optLong("size", -1);
        String digest = newest.optString("digest");
        if (!expectedUrl.equals(newest.optString("browser_download_url"))
                || !"uploaded".equals(newest.optString("state"))
                || size <= 0 || size > MAX_APK_BYTES || !digest.matches("sha256:[0-9a-f]{64}")) {
            throw new IOException("Invalid family APK asset for " + newestTag);
        }
        return new Release(newestTag, new URL(expectedUrl), size, digest.substring(7));
    }

    static long tagVersion(String tag) {
        Matcher match = TAG.matcher(tag);
        if (!match.matches()) return -1;
        return (Long.parseLong(match.group(1)) * 100_000 + Long.parseLong(match.group(2))) * 100_000
                + Long.parseLong(match.group(3));
    }

    static final class Release {
        final String tag;
        final URL url;
        final long size;
        final String sha256;

        Release(String tag, URL url, long size, String sha256) {
            this.tag = tag;
            this.url = url;
            this.size = size;
            this.sha256 = sha256;
        }
    }

    private static HttpsURLConnection open(Network network, URL start, Set<String> hosts)
            throws IOException {
        URL url = start;
        for (int redirect = 0; redirect <= 3; redirect++) {
            checkInterrupted();
            if (!"https".equals(url.getProtocol()) || !hosts.contains(url.getHost())
                    || url.getUserInfo() != null || (url.getPort() != -1 && url.getPort() != 443)) {
                throw new IOException("Unexpected update host");
            }
            HttpsURLConnection connection = (HttpsURLConnection) network.openConnection(url);
            connection.setInstanceFollowRedirects(false);
            connection.setConnectTimeout(10_000);
            connection.setReadTimeout(15_000);
            connection.setRequestProperty("User-Agent", "ShakeLab-family-update");
            try {
                int status = connection.getResponseCode();
                if (status == 200) return connection;
                String location = connection.getHeaderField("Location");
                if (status < 300 || status >= 400 || location == null) {
                    throw new IOException("Update server returned HTTP " + status);
                }
                url = new URL(url, location);
            } catch (IOException | RuntimeException error) {
                connection.disconnect();
                throw error;
            }
            connection.disconnect();
        }
        throw new IOException("Too many redirects for update");
    }

    private static long transfer(InputStream input, OutputStream output, long limit) throws IOException {
        byte[] buffer = new byte[8192];
        long transferred = 0;
        int read;
        while ((read = input.read(buffer)) != -1) {
            checkInterrupted();
            transferred += read;
            if (transferred > limit) throw new IOException("Update input exceeds its byte limit");
            output.write(buffer, 0, read);
        }
        return transferred;
    }

    private static void checkInterrupted() throws InterruptedIOException {
        if (Thread.currentThread().isInterrupted()) throw new InterruptedIOException();
    }

    private static String hex(byte[] bytes) {
        StringBuilder text = new StringBuilder(bytes.length * 2);
        for (byte value : bytes) {
            text.append(Character.forDigit((value & 0xff) >>> 4, 16));
            text.append(Character.forDigit(value & 0xf, 16));
        }
        return text.toString();
    }
}
