import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class WhiteboardServer {
    private static final int PORT = 5555;

    // Thread-safe list untuk menyimpan handler klien aktif
    private static final List<ClientHandler> clients = new CopyOnWriteArrayList<>();

    // Menyimpan riwayat stroke agar klien baru mendapat state papan terkini
    private static final List<String> strokeHistory = Collections.synchronizedList(new ArrayList<>());

    public static void main(String[] args) {
        ExecutorService pool = Executors.newCachedThreadPool();
        System.out.println("[SERVER] Collaborative Whiteboard Server berjalan di port " + PORT);

        try (ServerSocket serverSocket = new ServerSocket(PORT)) {
            while (true) {
                Socket clientSocket = serverSocket.accept();
                System.out.println("[SERVER] Klien terhubung: " + clientSocket.getRemoteSocketAddress());

                ClientHandler handler = new ClientHandler(clientSocket);
                clients.add(handler);
                pool.execute(handler);
            }
        } catch (IOException e) {
            System.err.println("[SERVER] Error pada ServerSocket: " + e.getMessage());
        } finally {
            pool.shutdown();
        }
    }

    // Menyiarkan pesan ke semua klien menggunakan Stream
    static void broadcast(String message, ClientHandler sender) {
        clients.stream()
                .filter(client -> client != sender)
                .forEach(client -> client.sendMessage(message));
    }

    static void broadcastAll(String message) {
        clients.forEach(client -> client.sendMessage(message));
    }

    private static class ClientHandler implements Runnable {
        private final Socket socket;
        private DataInputStream in;
        private DataOutputStream out;

        ClientHandler(Socket socket) {
            this.socket = socket;
        }

        @Override
        public void run() {
            try {
                // Inisialisasi input & output stream
                in = new DataInputStream(socket.getInputStream());
                out = new DataOutputStream(socket.getOutputStream());

                // Kirim riwayat coretan yang sudah ada ke klien baru
                synchronized (strokeHistory) {
                    for (String historyMsg : strokeHistory) {
                        sendMessage(historyMsg);
                    }
                }

                // Baca stream data secara terus-menerus
                while (true) {
                    String message = in.readUTF();
                    handleCommand(message);
                }
            } catch (EOFException e) {
                System.out.println("[SERVER] Klien menutup koneksi: " + socket.getRemoteSocketAddress());
            } catch (IOException e) {
                System.out.println("[SERVER] Koneksi terputus dari " + socket.getRemoteSocketAddress() + ": " + e.getMessage());
            } finally {
                cleanup();
            }
        }

        private void handleCommand(String message) {
            if ("CLEAR".equals(message)) {
                strokeHistory.clear();
                broadcastAll("CLEAR");
            } else if (message.startsWith("DRAW|")) {
                strokeHistory.add(message);
                broadcast(message, this);
            }
        }

        synchronized void sendMessage(String message) {
            try {
                if (out != null) {
                    out.writeUTF(message);
                    out.flush();
                }
            } catch (IOException e) {
                System.err.println("[SERVER] Gagal kirim ke klien: " + e.getMessage());
            }
        }

        private void cleanup() {
            clients.remove(this);
            try {
                if (socket != null && !socket.isClosed()) {
                    socket.close();
                }
            } catch (IOException ignored) {
            }
        }
    }
}