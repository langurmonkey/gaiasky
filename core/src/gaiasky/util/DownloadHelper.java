/*
 * Copyright (c) 2023 Gaia Sky - All rights reserved.
 *  This file is part of Gaia Sky, which is released under the Mozilla Public License 2.0.
 *  You may use, distribute and modify this code under the terms of MPL2.
 *  See the file LICENSE.md in the project root for full license details.
 */

package gaiasky.util;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Net.HttpMethods;
import com.badlogic.gdx.Net.HttpRequest;
import com.badlogic.gdx.Net.HttpResponse;
import com.badlogic.gdx.Net.HttpResponseListener;
import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.net.HttpStatus;
import com.badlogic.gdx.net.NetJavaImpl;
import com.badlogic.gdx.utils.TimeUtils;
import gaiasky.util.Logger.Log;
import gaiasky.util.i18n.I18n;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

/**
 * Useful utilities that help with downloads and connectivity checks.
 */
public class DownloadHelper {
    private static final Log logger = Logger.getLogger(DownloadHelper.class);

    /** Default timeout for HTTP(S) requests. **/
    private static final int TIMEOUT = 20_000;
    /** Modification of {@link NetJavaImpl} to never set doInput to false, as we want to read status codes. **/
    private static final ModifiedNetJavaImpl net = new ModifiedNetJavaImpl();

    /**
     * Checks for an internet connection and runs the appropriate callback depending on the outcome.
     *
     * @param success Success callback.
     * @param fail    Failure callback.
     */
    public static void checkInternetConnection(Runnable success, Runnable fail) {
        HttpRequest request = new HttpRequest(HttpMethods.GET);
        request.setFollowRedirects(true);
        request.setTimeOut(TIMEOUT);
        request.setUrl(Settings.INTERNET_CHECK_URL);
        Gdx.net.sendHttpRequest(request, new HttpResponseListener() {

            @Override
            public void handleHttpResponse(HttpResponse httpResponse) {
                var status = httpResponse.getStatus();
                if (status.getStatusCode() < HttpStatus.SC_BAD_REQUEST) {
                    // OK.
                    success.run();
                } else if (status.getStatusCode() < HttpStatus.SC_INTERNAL_SERVER_ERROR) {
                    // Client error.
                    fail.run();
                } else {
                    // Server error.
                    fail.run();
                }
            }

            @Override
            public void failed(Throwable t) {
                fail.run();
            }

            @Override
            public void cancelled() {
                fail.run();
            }
        });
    }

    /**
     * Downloads a file from the specified URL, with support for resuming interrupted downloads.
     * A new thread is spawned to handle the download, and various progress and completion callbacks are provided.
     * If the URL points to a local file (using the 'file://' protocol), it simply copies the file locally.
     *
     * @param url                The URL from which to download the file, or a local file path prefixed with 'file://'.
     * @param to                 The target {@link FileHandle} where the downloaded file will be saved.
     * @param offlineMode        A flag indicating whether the download should proceed in offline mode.
     *                           If true, the download will be skipped, and the {@code fail} callback will be executed.
     * @param progressDownload   A {@link ProgressRunnable} that reports the progress of the download (may be null).
     * @param progressHashResume A {@link ProgressRunnable} that reports the progress of resuming the download (may be null).
     * @param finish             A {@link Consumer<String>} callback that is invoked upon successful completion of the download.
     *                           It receives an empty string if the file is downloaded successfully or a hash if the download was resumed.
     * @param fail               A {@link Runnable} callback that is invoked if the download fails or is canceled.
     * @param cancel             A {@link Runnable} callback that is invoked if the download is canceled by the user.
     *
     * @return An {@link HttpRequest} object representing the HTTP request for the download.
     *         It can be used to cancel or modify the request if needed.
     *
     * @throws IllegalArgumentException if the provided URL is not valid or cannot be parsed.
     */
    public static HttpRequest downloadFile(String url,
                                           FileHandle to,
                                           boolean offlineMode,
                                           ProgressRunnable progressDownload,
                                           ProgressRunnable progressHashResume,
                                           Consumer<String> finish,
                                           Runnable fail,
                                           Runnable cancel) {

        if (url.startsWith("file://")) {
            // Local file!
            String srcString = url.replaceFirst("file://", "");
            Path source = Paths.get(srcString);
            logger.info("Using file:// protocol: " + srcString);
            if (Files.exists(source) && Files.isRegularFile(source) && Files.isReadable(source)) {
                Path target = Path.of(to.path());
                try {
                    Files.copy(source, target, StandardCopyOption.REPLACE_EXISTING);
                    // Run finish with empty digest
                    finish.accept("");
                } catch (IOException e) {
                    logger.error(I18n.msg("error.file.copy", srcString, to.path()));
                } catch (Exception e) {
                    logger.error(e);
                    if (fail != null) {
                        fail.run();
                    }
                }
            } else {
                logger.error(I18n.msg("error.loading.notexistent", srcString));
                if (fail != null)
                    fail.run();
            }
            return null;
        } else {
            // Make a 'GET' request to get the resource.
            HttpRequest request = new HttpRequest(HttpMethods.GET);
            request.setFollowRedirects(true);
            request.setTimeOut(TIMEOUT);
            request.setUrl(url);

            // Resume download if target file (?.tar.gz.part) exists.
            // Check temp file last modified date, and remove it if it is older than Constants#PART_FILE_MAX_AGE_MS.
            long age = TimeUtils.millis() - to.lastModified();
            if (age > Constants.getPartFileMaxAgeMs() && to.exists()) {
                to.delete();
            }
            boolean resume = to.exists() && to.name().endsWith(".part");
            long startSize;

            if (resume) {
                startSize = to.file().length();
                request.setHeader("Range", "bytes=" + startSize + "-");
                logger.info("Resuming download, part file found: " + to.file().toPath());
            } else {
                startSize = 0;
            }

            if (offlineMode) {
                if (fail != null) {
                    fail.run();
                }
            } else {
                sendRequest(request, url, resume, to, startSize, progressDownload, progressHashResume, finish, fail, cancel);
            }

            return request;
        }
    }

    /**
     * Tests if the provided URL is reachable. If reachable, runs the finish callback.
     * If not reachable, runs the fail callback. This method handles both files and directories.
     * <p>
     * For file URLs, it checks if the file exists and is readable.
     * For HTTP URLs, it checks if the server is responsive to a HEAD request.
     * If the URL points to a directory, it checks if the server redirects to a default file or responds with a directory listing.
     *
     * @param url    The URL to test, or a local file path prefixed with 'file://'.
     * @param finish A {@link Consumer<String>} callback that is invoked upon successful completion of the download.
     *               It receives a status message for possible logging.
     * @param fail   A {@link Runnable} callback that is invoked if the download fails or is canceled.
     *
     */
    public static void testConnection(String url, Consumer<String> finish, Runnable fail) {
        if (url.startsWith("file://")) {
            // Local file path check
            String srcString = url.replaceFirst("file://", "");
            Path source = Paths.get(srcString);
            logger.info("Using file:// protocol: " + srcString);
            if (Files.exists(source) && Files.isRegularFile(source) && Files.isReadable(source)) {
                // Local file exists, consider it as a successful "connection"
                finish.accept(srcString);
            } else {
                logger.error(I18n.msg("error.loading.notexistent", srcString));
                if (fail != null) {
                    fail.run();
                }
            }
        } else {
            // HTTP connection test using HEAD request
            HttpRequest request = new HttpRequest(HttpMethods.HEAD);
            request.setFollowRedirects(true);
            request.setTimeOut(TIMEOUT);
            request.setUrl(url);

            // Send the request to test connectivity
            sendTestRequest(request, url, (msg, statusCode) -> {
                // If the status code is in the 2xx range, consider it successful (200 OK or 301/302 redirect)
                if (statusCode >= 200 && statusCode < 300) {
                    finish.accept(url);
                } else {
                    // Connection failed due to an error status (e.g., 403, 404, etc.)
                    logger.debug("Connection failed with status code " + statusCode + ": " + url);
                    if (fail != null) {
                        fail.run();
                    }
                }

            }, fail);

        }
    }

    /**
     * Tests the given groups of URLs in order. Every group must have at least one URL that
     * answers, and the groups are tried in the given order.
     *
     * @param groups   Groups of alternative URLs. A group passes if any of its URLs answers.
     * @param progress Called with each URL just before it is requested, may be null.
     * @param onPass   Called with the URL that passed the last group once every group passed.
     * @param onFail   Called if some group has no URL that answers.
     */
    public static void testConnectionChain(List<List<String>> groups,
                                           Consumer<String> progress,
                                           Consumer<String> onPass,
                                           Runnable onFail) {
        probeConnectionChain(groups, 0, 0, null, progress, onPass, onFail);
    }

    private static void probeConnectionChain(List<List<String>> groups,
                                             int group,
                                             int index,
                                             String last,
                                             Consumer<String> progress,
                                             Consumer<String> onPass,
                                             Runnable onFail) {
        if (group >= groups.size()) {
            if (onPass != null) {
                onPass.accept(last);
            }
            return;
        }
        var urls = groups.get(group);
        if (index >= urls.size()) {
            if (onFail != null) {
                onFail.run();
            }
            return;
        }
        var url = urls.get(index);
        if (progress != null) {
            progress.accept(url);
        }
        testConnection(url,
                       ok -> probeConnectionChain(groups, group + 1, 0, url, progress, onPass, onFail),
                       () -> probeConnectionChain(groups, group, index + 1, last, progress, onPass, onFail));
    }

    /**
     * Send the given {@link HttpRequest} with the given parameters.
     *
     * @param request            The request.
     * @param url                The URL.
     * @param resume             Whether to resume past downloads.
     * @param to                 File to save the response.
     * @param startSize          Partial start size.
     * @param progressDownload   Runnable to run during download progress.
     * @param progressHashResume Runnable to run during hashing progress.
     * @param finish             Runnable to run if the download finished successfully.
     * @param fail               Runnable to run if the download failed.
     * @param cancel             Runnable to run if the download was cancelled.
     */
    public static void sendRequest(HttpRequest request,
                                   String url,
                                   boolean resume,
                                   FileHandle to,
                                   long startSize,
                                   ProgressRunnable progressDownload,
                                   ProgressRunnable progressHashResume,
                                   Consumer<String> finish,
                                   Runnable fail,
                                   Runnable cancel) {
        // Send the request, listen for the response
        Gdx.net.sendHttpRequest(request, new HttpResponseListener() {
            private boolean cancelled;

            @Override
            public void handleHttpResponse(HttpResponse httpResponse) {
                // Determine how much we have to download
                int status = httpResponse.getStatus().getStatusCode();
                if (status == 416) {
                    // Range not satisfiable, clean and try again.
                    if (resume) {
                        try {
                            Files.delete(to.file().toPath());
                        } catch (IOException e) {
                            logger.error(e);
                        }
                    }
                    sendRequest(request, url, false, to, 0, progressDownload, progressHashResume, finish, fail, cancel);

                    return;
                }
                long length = Long.parseLong(httpResponse.getHeader("Content-Length"));

                if (status < 400) {
                    // We're going to download the file, create the streams.
                    try {
                        InputStream is = httpResponse.getResultAsStream();
                        OutputStream os = to.write(resume);

                        byte[] bytes = new byte[1024];
                        int count;
                        long read = 0;
                        long lastTimeMs = System.currentTimeMillis();
                        long lastRead = 0;
                        double bytesPerMs = 0;
                        long totalLength = length + startSize;
                        logger.info(I18n.msg("gui.download.starting", url));
                        logger.info("Reading " + length + " bytes " + (resume ? "(resuming from " + startSize + ", total is " + totalLength + ")" : ""));
                        MessageDigest md = MessageDigest.getInstance("SHA-256");
                        DigestInputStream dis = new DigestInputStream(is, md);
                        // Keep reading bytes and storing them until there are no more.
                        while ((count = dis.read(bytes, 0, bytes.length)) != -1 && !cancelled) {
                            os.write(bytes, 0, count);
                            read += count;

                            // Compute progress value.
                            double progressValue = ((double) (startSize + read) / (double) totalLength) * 100;

                            // Compute speed.
                            long currentTimeMs = System.currentTimeMillis();
                            // Update each second.
                            boolean updateSpeed = currentTimeMs - lastTimeMs >= 1000;
                            if (updateSpeed) {
                                long elapsedMs = currentTimeMs - lastTimeMs;
                                long readInterval = read - lastRead;
                                bytesPerMs = (double) readInterval / elapsedMs;
                            }

                            // Run progress runnable.
                            if (progressDownload != null)
                                progressDownload.run(startSize + read, totalLength, progressValue, bytesPerMs);

                            // Reset.
                            if (updateSpeed) {
                                lastTimeMs = currentTimeMs;
                                lastRead = read;
                            }
                        }
                        is.close();
                        os.close();
                        logger.info(I18n.msg("gui.download.finished", to.file().toPath()));

                        // Get digest and run finish runnable.
                        if (finish != null && !cancelled) {
                            if (resume) {
                                // We have only read part of the file, the digest is not valid!
                                // Compute digest
                                try (var fis = to.read()) {
                                    logger.info("Recomputing sha156 checksum due to being a resumed download: " + to.file().toPath());
                                    md.reset();
                                    length = to.length();
                                    read = 0;
                                    while ((count = fis.read(bytes, 0, bytes.length)) != -1) {
                                        md.update(bytes, 0, count);
                                        read += count;

                                        // Compute progress value.
                                        double progressValue = ((double) read / (double) length) * 100;

                                        // Compute speed.
                                        long currentTimeMs = System.currentTimeMillis();
                                        // Update each second.
                                        boolean updateSpeed = currentTimeMs - lastTimeMs >= 1000;
                                        if (updateSpeed) {
                                            long elapsedMs = currentTimeMs - lastTimeMs;
                                            long readInterval = read - lastRead;
                                            bytesPerMs = (double) readInterval / elapsedMs;
                                        }

                                        // Run progress runnable.
                                        if (progressHashResume != null)
                                            progressHashResume.run(read, length, progressValue, bytesPerMs);
                                    }
                                } catch (IOException e) {
                                    logger.error("Failed computing sha256 checksum of resumed download.", e);
                                }

                            }
                            byte[] digestBytes = md.digest();
                            String digest = bytesToHex(digestBytes);
                            finish.accept(digest);
                        }
                    } catch (Exception e) {
                        logger.error(e);
                        if (fail != null)
                            fail.run();
                    }
                } else {
                    logger.error(I18n.msg("gui.download.error.httpstatus", status));
                    if (fail != null)
                        fail.run();
                }
            }

            private String bytesToHex(byte[] hash) {
                StringBuilder hexString = new StringBuilder(2 * hash.length);
                for (byte b : hash) {
                    String hex = Integer.toHexString(0xff & b);
                    if (hex.length() == 1) {
                        hexString.append('0');
                    }
                    hexString.append(hex);
                }
                return hexString.toString();
            }

            @Override
            public void failed(Throwable t) {
                logger.error(I18n.msg("gui.download.fail"));
                if (fail != null)
                    fail.run();
            }

            @Override
            public void cancelled() {
                logger.error(I18n.msg("gui.download.cancelled", url));
                cancelled = true;
                if (cancel != null)
                    cancel.run();
            }
        });
    }

    /**
     * Sends a simple HTTP HEAD request to the given URL to test the connection.
     * If the server responds successfully (status code 2xx), the finish callback is called.
     * If the server responds with an error or the request fails, the fail callback is called.
     *
     * @param request The request.
     * @param url     The URL.
     * @param finish  A {@link BiConsumer} callback that runs if the connection is successful, with a message and the status code.
     * @param fail    A {@link Runnable} callback that runs if the connection fails.
     */
    public static void sendTestRequest(HttpRequest request, String url, BiConsumer<String, Integer> finish, Runnable fail) {
        // Send the request to test connectivity

        // Here we use a modification of GDX's net implementation. Usually, GDX sets
        // doInput to false for HEAD requests, which prevents the input stream to be read. This
        // causes the response code to be -1 always. Our modification forces doInput to true, so
        // that we can use HEAD requests and still read the response.
        net.sendHttpRequest(request, new HttpResponseListener() {
            @Override
            public void handleHttpResponse(HttpResponse httpResponse) {
                int status = httpResponse.getStatus().getStatusCode();

                // Check if the response status code indicates success (2xx)
                if (status >= 200 && status < 300) {
                    finish.accept(url, status);
                } else {
                    // If the server returns an error (e.g., 403, 404), handle it as a failure
                    finish.accept("Connection failed with status code " + status + ": " + url, status);
                }
                // Close the response body immediately after checking the status code
                try {
                    httpResponse.getResultAsStream().close(); // Close the body stream immediately
                } catch (IOException e) {
                    logger.error("Failed to close response stream", e);
                }
            }

            @Override
            public void failed(Throwable t) {
                // If the request fails (e.g., no response), handle it as a failure
                logger.error("Connection test failed: " + url, t);
                if (fail != null) fail.run();
            }

            @Override
            public void cancelled() {
                // If the request is cancelled, handle it as a failure
                logger.error("Connection test cancelled: " + url);
                if (fail != null) fail.run();
            }
        });
    }


}
