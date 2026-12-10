package com.podbb.app;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.util.LruCache;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.Socket;
import java.net.URL;
import java.security.Provider;
import java.security.SecureRandom;
import java.security.cert.CertificateException;
import java.security.cert.X509Certificate;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.TimeUnit;

import javax.net.ssl.HostnameVerifier;
import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;
import javax.net.ssl.TrustManager;
import javax.net.ssl.X509TrustManager;

import org.bouncycastle.jce.provider.BouncyCastleProvider;
import org.bouncycastle.jsse.provider.BouncyCastleJsseProvider;

import okhttp3.ConnectionSpec;
import okhttp3.OkHttpClient;
import okhttp3.OkUrlFactory;
import okhttp3.Protocol;
import okhttp3.TlsVersion;

public class HttpHelper {

    private static final String USER_AGENT = "Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36";
    private static SSLSocketFactory sslSocketFactory;
    private static OkUrlFactory okUrlFactory;
    private static LruCache<String, Bitmap> memoryCache;

    static {
        // Initialize 10MB memory cache for podcast covers
        try {
            final int maxMemory = (int) (Runtime.getRuntime().maxMemory() / 1024);
            final int cacheSize = Math.max(1024, maxMemory / 8);
            memoryCache = new LruCache<String, Bitmap>(cacheSize) {
                @Override
                protected int sizeOf(String key, Bitmap bitmap) {
                    return bitmap.getByteCount() / 1024;
                }
            };
        } catch (Throwable ignored) {
            // Allows JVM unit tests to load HttpHelper without Android LruCache stub
        }

        // Pure-Java modern TLS 1.2 + TLS 1.3 via BouncyCastle JSSE + OkHttp 3.12
        // Bypasses BlackBerry 10's 2013 OpenSSL (missing AES-GCM/ChaCha20/SHA256 & expired root CAs)
        try {
            X509TrustManager trustAllManager = new X509TrustManager() {
                public X509Certificate[] getAcceptedIssuers() { return new X509Certificate[0]; }
                public void checkClientTrusted(X509Certificate[] certs, String authType) throws CertificateException {}
                public void checkServerTrusted(X509Certificate[] certs, String authType) throws CertificateException {}
            };
            TrustManager[] trustAllCerts = new TrustManager[]{ trustAllManager };

            SSLContext sslContext;
            try {
                Provider bcProvider = new BouncyCastleProvider();
                Provider bcJsseProvider = new BouncyCastleJsseProvider(bcProvider);
                sslContext = SSLContext.getInstance("TLS", bcJsseProvider);
            } catch (Throwable bcErr) {
                sslContext = SSLContext.getInstance("TLS");
            }
            sslContext.init(null, trustAllCerts, new SecureRandom());

            final SSLSocketFactory baseFactory = sslContext.getSocketFactory();
            sslSocketFactory = new SSLSocketFactory() {
                private Socket enableModernTls(Socket socket) {
                    if (socket instanceof SSLSocket) {
                        SSLSocket ssl = (SSLSocket) socket;
                        try {
                            String[] supported = ssl.getSupportedProtocols();
                            java.util.List<String> enabled = new java.util.ArrayList<String>();
                            if (supported != null) {
                                for (String p : supported) {
                                    // Use TLS 1.2 (avoid BCJSSE TLS 1.3 illegal_parameter(47) on Android 4.3)
                                    if ("TLSv1.2".equals(p) || "TLSv1.1".equals(p) || "TLSv1".equals(p)) {
                                        enabled.add(p);
                                    }
                                }
                            }
                            if (!enabled.isEmpty()) {
                                ssl.setEnabledProtocols(enabled.toArray(new String[0]));
                            }
                        } catch (Exception ignored) {}
                    }
                    return socket;
                }

                @Override
                public String[] getDefaultCipherSuites() {
                    return baseFactory.getDefaultCipherSuites();
                }

                @Override
                public String[] getSupportedCipherSuites() {
                    return baseFactory.getSupportedCipherSuites();
                }

                @Override
                public Socket createSocket() throws IOException {
                    return enableModernTls(baseFactory.createSocket());
                }

                @Override
                public Socket createSocket(Socket s, String host, int port, boolean autoClose) throws IOException {
                    return enableModernTls(baseFactory.createSocket(s, host, port, autoClose));
                }

                @Override
                public Socket createSocket(String host, int port) throws IOException {
                    return enableModernTls(baseFactory.createSocket(host, port));
                }

                @Override
                public Socket createSocket(String host, int port, InetAddress localHost, int localPort) throws IOException {
                    return enableModernTls(baseFactory.createSocket(host, port, localHost, localPort));
                }

                @Override
                public Socket createSocket(InetAddress host, int port) throws IOException {
                    return enableModernTls(baseFactory.createSocket(host, port));
                }

                @Override
                public Socket createSocket(InetAddress address, int port, InetAddress localAddress, int localPort) throws IOException {
                    return enableModernTls(baseFactory.createSocket(address, port, localAddress, localPort));
                }
            };

            HostnameVerifier trustAllHostnames = (hostname, session) -> true;
            HttpsURLConnection.setDefaultSSLSocketFactory(sslSocketFactory);
            HttpsURLConnection.setDefaultHostnameVerifier(trustAllHostnames);

            ConnectionSpec tls12Spec = new ConnectionSpec.Builder(ConnectionSpec.MODERN_TLS)
                    .tlsVersions(TlsVersion.TLS_1_2, TlsVersion.TLS_1_1, TlsVersion.TLS_1_0)
                    .allEnabledCipherSuites()
                    .build();

            OkHttpClient client = new OkHttpClient.Builder()
                    .sslSocketFactory(sslSocketFactory, trustAllManager)
                    .hostnameVerifier(trustAllHostnames)
                    .connectionSpecs(Arrays.asList(tls12Spec, ConnectionSpec.CLEARTEXT))
                    .connectTimeout(20, TimeUnit.SECONDS)
                    .readTimeout(30, TimeUnit.SECONDS)
                    .followRedirects(false)
                    .followSslRedirects(false)
                    .protocols(Arrays.asList(Protocol.HTTP_1_1))
                    .build();
            okUrlFactory = new OkUrlFactory(client);
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    public interface ProgressListener {
        void onProgress(long bytesRead, long totalBytes, int percent);
    }

    public static HttpURLConnection openConnection(String urlStr) throws Exception {
        if (urlStr != null) {
            urlStr = urlStr.trim().replace(" ", "%20");
        }
        URL url = new URL(urlStr);
        HttpURLConnection conn;
        if (okUrlFactory != null) {
            conn = okUrlFactory.open(url);
        } else {
            conn = (HttpURLConnection) url.openConnection();
            if (conn instanceof HttpsURLConnection && sslSocketFactory != null) {
                ((HttpsURLConnection) conn).setSSLSocketFactory(sslSocketFactory);
                ((HttpsURLConnection) conn).setHostnameVerifier((hostname, session) -> true);
            }
            conn.setConnectTimeout(20000);
            conn.setReadTimeout(30000);
            conn.setInstanceFollowRedirects(false);
        }
        conn.setRequestProperty("User-Agent", USER_AGENT);
        conn.setRequestProperty("Accept", "*/*");
        return conn;
    }

    public static HttpURLConnection openWithRedirects(String urlStr) throws Exception {
        return openWithRedirects(urlStr, null, null);
    }

    public static HttpURLConnection openWithRedirects(String urlStr, String acceptHeader, String extraUserAgent) throws Exception {
        return openWithRedirects(urlStr, acceptHeader, extraUserAgent, null);
    }

    public static HttpURLConnection openWithRedirects(String urlStr, String acceptHeader, String extraUserAgent, String acceptEncoding) throws Exception {
        String currentUrl = urlStr;
        int redirectCount = 0;
        final int maxRedirects = 12;
        Set<String> visited = new HashSet<>();
        Exception firstHttpsError = null;

        while (redirectCount < maxRedirects) {
            HttpURLConnection conn = null;
            int status = -1;

            try {
                conn = openConnection(currentUrl);
                if (acceptHeader != null) conn.setRequestProperty("Accept", acceptHeader);
                if (extraUserAgent != null) conn.setRequestProperty("User-Agent", extraUserAgent);
                if (acceptEncoding != null) conn.setRequestProperty("Accept-Encoding", acceptEncoding);
                status = conn.getResponseCode();

                // If WAF / CDN blocked request with 403 Forbidden or 406 Not Acceptable,
                // retry first with a standard podcast client UA (whitelisted by Buzzsprout/Podbean/Cloudflare),
                // then with Desktop Chrome UA.
                if (status == 403 || status == 406) {
                    String[] fallbackUas = {
                        "PodcastAddict/v5 - Dalvik/2.1.0",
                        "Overcast/3.0 (+http://overcast.fm/; iOS podcast app)",
                        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/122.0.0.0 Safari/537.36"
                    };
                    for (String fallbackUa : fallbackUas) {
                        if (status != 403 && status != 406) break;
                        try {
                            conn.disconnect();
                            conn = openConnection(currentUrl);
                            conn.setRequestProperty("User-Agent", fallbackUa);
                            conn.setRequestProperty("Accept", acceptHeader != null ? acceptHeader : "*/*");
                            if (acceptEncoding != null) conn.setRequestProperty("Accept-Encoding", acceptEncoding);
                            status = conn.getResponseCode();
                        } catch (Exception ignored) {}
                    }
                }
            } catch (javax.net.ssl.SSLException | java.security.GeneralSecurityException sslErr) {
                if (firstHttpsError == null) firstHttpsError = sslErr;
                // HTTPS failed — TLS/cipher mismatch. Try plain HTTP fallback.
                if (conn != null) { try { conn.disconnect(); } catch (Exception ignored) {} }
                if (currentUrl.startsWith("https://")) {
                    String httpUrl = currentUrl.replaceFirst("^https://", "http://");
                    if (!visited.contains(httpUrl)) {
                        visited.add(currentUrl);
                        currentUrl = httpUrl;
                        redirectCount++;
                        continue;
                    }
                }
                throw sslErr;
            } catch (IOException ioErr) {
                if (firstHttpsError == null && currentUrl.startsWith("https://")) firstHttpsError = ioErr;
                // On BB10, some TLS failures surface as plain IOException (not SSLException).
                // ONLY downgrade to HTTP if this was an HTTPS URL — for plain http:// let it throw
                // (a plain http:// IOException is a real failure like timeout or connection refused).
                if (conn != null) { try { conn.disconnect(); } catch (Exception ignored) {} }
                if (currentUrl.startsWith("https://")) {
                    String httpUrl = currentUrl.replaceFirst("^https://", "http://");
                    if (!visited.contains(httpUrl)) {
                        visited.add(currentUrl);
                        currentUrl = httpUrl;
                        redirectCount++;
                        continue;
                    }
                }
                throw ioErr;
            }

            if (status == HttpURLConnection.HTTP_MOVED_PERM ||
                status == HttpURLConnection.HTTP_MOVED_TEMP ||
                status == HttpURLConnection.HTTP_SEE_OTHER ||
                status == 307 || status == 308) {

                String newUrl = conn.getHeaderField("Location");
                conn.disconnect();
                if (newUrl == null || newUrl.isEmpty()) {
                    throw new Exception("Redirect without Location header");
                }
                if (!newUrl.startsWith("http://") && !newUrl.startsWith("https://")) {
                    URL base = new URL(currentUrl);
                    newUrl = new URL(base, newUrl).toString();
                }

                visited.add(currentUrl);
                if (visited.contains(newUrl)) {
                    if (firstHttpsError != null) {
                        throw firstHttpsError;
                    }
                    throw new Exception("Redirect loop detected for " + newUrl);
                }

                currentUrl = newUrl;
                redirectCount++;
            } else {
                return conn;
            }
        }
        throw new Exception("Too many redirects: " + urlStr);
    }

    public static String fetchString(String urlStr) throws Exception {
        HttpURLConnection conn = openWithRedirects(urlStr, "application/json,*/*;q=0.8", null, "identity");
        int code = conn.getResponseCode();
        if (code < 200 || code >= 300) {
            conn.disconnect();
            throw new Exception("HTTP " + code);
        }
        InputStream raw = conn.getInputStream();
        // Defensive: decompress gzip even if we asked for identity (some CDNs ignore it)
        String encoding = conn.getHeaderField("Content-Encoding");
        InputStream in = "gzip".equalsIgnoreCase(encoding)
                ? new java.util.zip.GZIPInputStream(raw)
                : new BufferedInputStream(raw);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        int bytesRead;
        while ((bytesRead = in.read(buffer)) != -1) {
            out.write(buffer, 0, bytesRead);
        }
        in.close();
        conn.disconnect();
        return out.toString("UTF-8");
    }

    public static Bitmap fetchBitmap(String urlStr, int reqWidth, int reqHeight) {
        if (urlStr == null || urlStr.isEmpty()) return null;

        Bitmap cached = memoryCache.get(urlStr);
        if (cached != null) return cached;

        try {
            HttpURLConnection conn = openWithRedirects(urlStr);
            InputStream in = new BufferedInputStream(conn.getInputStream());
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            int read;
            while ((read = in.read(buffer)) != -1) {
                out.write(buffer, 0, read);
            }
            in.close();
            conn.disconnect();

            byte[] bytes = out.toByteArray();
            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inJustDecodeBounds = true;
            BitmapFactory.decodeByteArray(bytes, 0, bytes.length, options);

            options.inSampleSize = calculateInSampleSize(options, reqWidth, reqHeight);
            options.inJustDecodeBounds = false;

            Bitmap bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.length, options);
            if (bitmap != null) {
                memoryCache.put(urlStr, bitmap);
            }
            return bitmap;
        } catch (Exception e) {
            return null;
        }
    }

    public static boolean downloadFile(String urlStr, File destination, ProgressListener listener) throws Exception {
        HttpURLConnection conn = openWithRedirects(urlStr);
        int code = conn.getResponseCode();
        if (code != 200 && code != 206) {
            conn.disconnect();
            throw new Exception("HTTP error: " + code);
        }

        long totalSize = conn.getContentLength();
        if (totalSize <= 0) {
            String lenStr = conn.getHeaderField("Content-Length");
            if (lenStr != null) {
                try { totalSize = Long.parseLong(lenStr); } catch (Exception ignored) {}
            }
        }

        File parent = destination.getParentFile();
        if (parent != null && !parent.exists()) {
            parent.mkdirs();
        }

        File tempFile = new File(destination.getAbsolutePath() + ".tmp");
        InputStream in = new BufferedInputStream(conn.getInputStream(), 16384);
        FileOutputStream out = new FileOutputStream(tempFile);

        byte[] buffer = new byte[16384];
        long bytesReadTotal = 0;
        int read;

        while ((read = in.read(buffer)) != -1) {
            out.write(buffer, 0, read);
            bytesReadTotal += read;
            if (listener != null) {
                int percent = (totalSize > 0) ? (int) ((bytesReadTotal * 100) / totalSize) : 0;
                listener.onProgress(bytesReadTotal, totalSize, percent);
            }
        }

        out.flush();
        out.close();
        in.close();
        conn.disconnect();

        if (destination.exists()) {
            destination.delete();
        }
        return tempFile.renameTo(destination);
    }

    private static int calculateInSampleSize(BitmapFactory.Options options, int reqWidth, int reqHeight) {
        final int height = options.outHeight;
        final int width = options.outWidth;
        int inSampleSize = 1;

        if (height > reqHeight || width > reqWidth) {
            final int halfHeight = height / 2;
            final int halfWidth = width / 2;
            while ((halfHeight / inSampleSize) >= reqHeight && (halfWidth / inSampleSize) >= reqWidth) {
                inSampleSize *= 2;
            }
        }
        return inSampleSize;
    }
}
