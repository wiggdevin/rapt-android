package com.zerosum.raptcards;

import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Log;
import java.io.Closeable;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyPairGenerator;
import java.security.KeyStore;
import java.security.spec.ECGenParameterSpec;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;

/**
 * A server on the device, behind the WebView's proxy, for what only a server can do. It answers for
 * any host over TLS, with a key made on the device and a certificate the test has the WebView accept.
 */
final class LocalSite implements Closeable {

    private static final String TAG = "RaptRequests";

    /** Every address this server was asked for, over a connection the WebView accepted. */
    final List<String> asked = new CopyOnWriteArrayList<>();

    private final Map<String, String> pages = new ConcurrentHashMap<>();
    private final Map<String, String> redirects = new ConcurrentHashMap<>();
    private final SSLSocketFactory tls;
    private final ServerSocket listener;

    LocalSite() throws GeneralSecurityException, IOException {
        tls = context().getSocketFactory();
        listener = new ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"));
        new Thread(this::accept).start();
    }

    int port() {
        return listener.getLocalPort();
    }

    void page(String url, String html) {
        pages.put(url, html);
    }

    void redirect(String from, String to) {
        redirects.put(from, to);
    }

    @Override
    public void close() throws IOException {
        listener.close();
    }

    private void accept() {
        while (!listener.isClosed()) {
            try {
                final Socket socket = listener.accept();
                new Thread(() -> answer(socket)).start();
            } catch (IOException e) {
                Log.i(TAG, "server stopped listening: " + e.getMessage());
            }
        }
    }

    /** One request: the proxy's CONNECT in the clear, then the request itself over TLS. */
    private void answer(Socket socket) {
        try (Socket plain = socket) {
            final String[] connect = readHead(plain.getInputStream()).split(" ");
            if (connect.length < 2 || !"CONNECT".equals(connect[0])) {
                return;
            }
            final String host = connect[1].split(":")[0];
            plain.getOutputStream().write("HTTP/1.1 200 Connection established\r\n\r\n".getBytes(StandardCharsets.US_ASCII));
            try (SSLSocket secure = (SSLSocket) tls.createSocket(plain, host, plain.getPort(), true)) {
                secure.setUseClientMode(false);
                final String[] request = readHead(secure.getInputStream()).split(" ");
                if (request.length < 2) {
                    return;
                }
                final String url = "https://" + host + request[1];
                asked.add(url);
                Log.i(TAG, "server was asked for " + url);
                respond(secure.getOutputStream(), url);
            }
        } catch (IOException e) {
            // The WebView hangs up on a certificate it has not yet accepted, and then asks again.
            Log.i(TAG, "server connection ended: " + e.getMessage());
        }
    }

    /** A request's first line and headers, or nothing when the other side hung up first. */
    private static String readHead(InputStream in) throws IOException {
        final StringBuilder head = new StringBuilder();
        int next;
        while (head.indexOf("\r\n\r\n") < 0 && (next = in.read()) >= 0) {
            head.append((char) next);
        }
        return head.indexOf("\r\n\r\n") < 0 ? "" : head.toString();
    }

    private void respond(OutputStream out, String url) throws IOException {
        final String to = redirects.get(url);
        final String html = pages.get(url);
        final byte[] body = html == null ? new byte[0] : html.getBytes(StandardCharsets.UTF_8);
        final String status = to != null ? "302 Found\r\nLocation: " + to : html != null ? "200 OK" : "404 Not Found";
        out.write(
            ("HTTP/1.1 " + status + "\r\nContent-Type: text/html; charset=utf-8\r\nContent-Length: " + body.length
                + "\r\nCache-Control: no-store\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.US_ASCII)
        );
        out.write(body);
        out.flush();
    }

    private static SSLContext context() throws GeneralSecurityException, IOException {
        final KeyPairGenerator keys = KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC, "AndroidKeyStore");
        keys.initialize(
            new KeyGenParameterSpec.Builder("rapt-test-server", KeyProperties.PURPOSE_SIGN)
                .setAlgorithmParameterSpec(new ECGenParameterSpec("secp256r1"))
                .setDigests(KeyProperties.DIGEST_NONE, KeyProperties.DIGEST_SHA256)
                .build()
        );
        keys.generateKeyPair();
        final KeyStore store = KeyStore.getInstance("AndroidKeyStore");
        store.load(null);
        final KeyManagerFactory managers = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
        managers.init(store, null);
        final SSLContext context = SSLContext.getInstance("TLS");
        context.init(managers.getKeyManagers(), null, null);
        return context;
    }
}
