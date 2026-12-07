package io.github.tjkdev1.customquesting.client.livesync;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.net.BindException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.UnknownHostException;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.Base64;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.LockSupport;
import java.util.function.IntSupplier;
import java.util.random.RandomGenerator;

// The local editor server: a WebSocket on 127.0.0.1 that lives as long as one editor session. Runs only in the game
// client. See docs/EDITORS.md#security.
public final class EditorServer implements AutoCloseable {
    // IANA's dynamic port range, 49152 to 65535. The operating system's own choice isn't random: Windows hands out
    // ports in order.
    static final int FIRST_PORT = 49152;
    static final int PORT_COUNT = 16384;
    static final int BIND_ATTEMPTS = 32;

    // Long enough for a browser to send its handshake; a connection that sends nothing doesn't hold a thread forever.
    static final Duration HANDSHAKE_TIMEOUT = Duration.ofSeconds(10);
    // A pause after accept fails for another reason than close(), such as running out of file descriptors.
    private static final long ACCEPT_RETRY_NANOS = 100_000_000;
    // The accept thread ends as soon as it's scheduled after close(); this only bounds a stuck one.
    private static final Duration ACCEPTOR_STOP_TIMEOUT = Duration.ofSeconds(5);

    // Not getLoopbackAddress, which returns ::1 when the JVM prefers IPv6.
    static final InetAddress LOOPBACK = loopback();

    private final ServerSocket socket;
    private final String token;
    private final EditorHandshake handshake;
    private final Duration handshakeTimeout;
    private final Set<Socket> connections = ConcurrentHashMap.newKeySet();
    private final Thread acceptor;

    private EditorServer(ServerSocket socket, String token, Set<String> hostedOrigins, Duration handshakeTimeout) {
        this.socket = socket;
        this.token = token;
        this.handshake = new EditorHandshake(socket.getLocalPort(), token, hostedOrigins);
        this.handshakeTimeout = handshakeTimeout;
        this.acceptor = Thread.ofVirtual().name("customquesting-editor-accept").start(this::accept);
    }

    // hostedOrigins: origins of the hosted web editor, such as "https://editor.example". The editor site's domain is
    // an open decision in docs/DESIGN.md, so callers pass none and only the server's own origin is allowed.
    public static EditorServer start(Set<String> hostedOrigins) {
        var random = new SecureRandom();
        byte[] token = new byte[32];
        random.nextBytes(token);
        return start(
                hostedOrigins,
                Base64.getUrlEncoder().withoutPadding().encodeToString(token),
                randomPorts(random),
                HANDSHAKE_TIMEOUT);
    }

    static IntSupplier randomPorts(RandomGenerator random) {
        return () -> FIRST_PORT + random.nextInt(PORT_COUNT);
    }

    static EditorServer start(Set<String> hostedOrigins, String token, IntSupplier ports, Duration handshakeTimeout) {
        for (int attempt = 0; attempt < BIND_ATTEMPTS; attempt++) {
            ServerSocket socket = newServerSocket();
            try {
                socket.bind(new InetSocketAddress(LOOPBACK, ports.getAsInt()));
                return new EditorServer(socket, token, hostedOrigins, handshakeTimeout);
            } catch (BindException taken) {
                closeQuietly(socket);
            } catch (IOException e) {
                closeQuietly(socket);
                throw new UncheckedIOException(e);
            }
        }
        throw new UncheckedIOException(
                new BindException("No free port on 127.0.0.1 after " + BIND_ATTEMPTS + " attempts"));
    }

    public int port() {
        return socket.getLocalPort();
    }

    public String token() {
        return token;
    }

    InetAddress address() {
        return socket.getInetAddress();
    }

    @Override
    public void close() {
        closeQuietly(socket);
        connections.forEach(EditorServer::closeQuietly);
        // With a virtual thread blocked in accept, ServerSocket.close only wakes it, and the socket stops listening
        // when that thread leaves accept (NioSocketImpl.close and endAccept in JDK 21). Until then new connections
        // still succeed.
        try {
            acceptor.join(ACCEPTOR_STOP_TIMEOUT);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private void accept() {
        while (!socket.isClosed()) {
            try {
                Socket connection = socket.accept();
                connections.add(connection);
                // close() may have run between accept and add, and then never sees this connection.
                if (socket.isClosed()) {
                    closeQuietly(connection);
                    return;
                }
                Thread.ofVirtual().name("customquesting-editor-connection").start(() -> serve(connection));
            } catch (IOException failed) {
                // close() waits for this thread, so it ends without the pause. Any other failure pauses instead of
                // spinning.
                if (socket.isClosed()) {
                    return;
                }
                LockSupport.parkNanos(ACCEPT_RETRY_NANOS);
            }
        }
    }

    private void serve(Socket connection) {
        // A deadline for the whole handshake: a read timeout would restart with every byte a slow client sends.
        Thread deadline = Thread.ofVirtual().start(() -> {
            try {
                Thread.sleep(handshakeTimeout);
                closeQuietly(connection);
            } catch (InterruptedException answered) {
                // The handshake finished in time, or the connection ended first.
            }
        });
        try (connection) {
            // Both readers take one byte at a time; the buffers turn that into few system calls.
            InputStream in = new BufferedInputStream(connection.getInputStream());
            OutputStream out = new BufferedOutputStream(connection.getOutputStream());
            EditorResponse response = handshake.answer(EditorRequest.read(in));
            response.write(out);
            deadline.interrupt();
            if (response.isUpgrade()) {
                EditorSocket.serve(in, out);
            }
        } catch (IOException dropped) {
            // A malformed request, a timeout or a closed browser tab ends only this connection.
        } finally {
            deadline.interrupt();
            connections.remove(connection);
        }
    }

    private static InetAddress loopback() {
        try {
            return InetAddress.getByAddress(new byte[] {127, 0, 0, 1});
        } catch (UnknownHostException e) {
            throw new IllegalStateException("getByAddress accepts every four-byte address", e);
        }
    }

    private static ServerSocket newServerSocket() {
        try {
            return new ServerSocket();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static void closeQuietly(AutoCloseable closeable) {
        try {
            closeable.close();
        } catch (Exception ignored) {
            // The socket is being discarded either way, and a failed close leaves nothing to undo.
        }
    }
}
