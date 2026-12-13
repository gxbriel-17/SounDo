package com.gxbriel.soundo.buildlogic;

import java.io.File;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.util.Locale;
import org.gradle.api.DefaultTask;
import org.gradle.api.GradleException;
import org.gradle.api.provider.Property;
import org.gradle.api.file.RegularFileProperty;
import org.gradle.api.tasks.Input;
import org.gradle.api.tasks.OutputFile;
import org.gradle.api.tasks.TaskAction;
import org.gradle.work.DisableCachingByDefault;

@DisableCachingByDefault(because = "The task verifies or downloads a pinned external executable")
public abstract class DownloadBundledYtDlpTask extends DefaultTask {
    @Input
    public abstract Property<String> getBundledVersion();

    @Input
    public abstract Property<String> getExpectedSha256();

    @OutputFile
    public abstract RegularFileProperty getOutputFile();

    @TaskAction
    public void provideVerifiedBinary() {
        File destination = getOutputFile().get().getAsFile();
        destination.getParentFile().mkdirs();
        if (destination.isFile() && sha256(destination).equalsIgnoreCase(getExpectedSha256().get())) {
            getLogger().lifecycle(
                    "Verified bundled yt-dlp {} SHA-256={}",
                    getBundledVersion().get(),
                    getExpectedSha256().get().toUpperCase(Locale.ROOT));
            return;
        }

        File temporaryFile = new File(destination.getParentFile(), destination.getName() + ".download");
        try {
            URI uri = URI.create(
                    "https://github.com/yt-dlp/yt-dlp/releases/download/"
                            + getBundledVersion().get()
                            + "/yt-dlp");
            HttpURLConnection connection = (HttpURLConnection) uri.toURL().openConnection();
            try {
                connection.setInstanceFollowRedirects(true);
                connection.setRequestProperty("User-Agent", "Mozilla/5.0");
                connection.setConnectTimeout(15_000);
                connection.setReadTimeout(30_000);
                int status = connection.getResponseCode();
                if (status < 200 || status >= 300) {
                    throw new GradleException("Pinned yt-dlp download failed with HTTP " + status);
                }
                try (InputStream input = connection.getInputStream();
                        OutputStream output = Files.newOutputStream(temporaryFile.toPath())) {
                    input.transferTo(output);
                }
            } finally {
                connection.disconnect();
            }

            String actualSha256 = sha256(temporaryFile);
            if (!actualSha256.equalsIgnoreCase(getExpectedSha256().get())) {
                throw new GradleException(
                        "Pinned yt-dlp checksum mismatch: expected="
                                + getExpectedSha256().get()
                                + " actual="
                                + actualSha256);
            }
            Files.move(temporaryFile.toPath(), destination.toPath(), StandardCopyOption.REPLACE_EXISTING);
            getLogger().lifecycle(
                    "Downloaded and verified yt-dlp {} SHA-256={}",
                    getBundledVersion().get(),
                    actualSha256.toUpperCase(Locale.ROOT));
        } catch (Exception error) {
            throw new GradleException(
                    "Unable to provide verified yt-dlp "
                            + getBundledVersion().get()
                            + " (sha256="
                            + getExpectedSha256().get()
                            + ")",
                    error);
        } finally {
            try {
                Files.deleteIfExists(temporaryFile.toPath());
            } catch (Exception ignored) {
                // A failed cleanup must not hide the original download or checksum error.
            }
        }
    }

    private static String sha256(File file) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            try (InputStream input = Files.newInputStream(file.toPath())) {
                byte[] buffer = new byte[16 * 1024];
                int count;
                while ((count = input.read(buffer)) >= 0) {
                    digest.update(buffer, 0, count);
                }
            }
            StringBuilder result = new StringBuilder();
            for (byte value : digest.digest()) {
                result.append(String.format(Locale.ROOT, "%02x", value & 0xff));
            }
            return result.toString();
        } catch (Exception error) {
            throw new GradleException("Unable to hash bundled yt-dlp file " + file, error);
        }
    }
}
