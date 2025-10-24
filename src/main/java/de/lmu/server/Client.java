
package de.lmu.server;

import java.io.*;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.Executors;

/** Einfacher Konsolen-Client. */
public class Client {
    public static void main(String[] args) throws Exception {
        String host = (args.length > 0) ? args[0] : "localhost";
        int port = (args.length > 1) ? Integer.parseInt(args[1]) : 8080;

        try (Socket s = new Socket(host, port)) {
            var in = new BufferedReader(new InputStreamReader(s.getInputStream(), StandardCharsets.UTF_8));
            var out = new BufferedWriter(new OutputStreamWriter(s.getOutputStream(), StandardCharsets.UTF_8));

            var pool = Executors.newSingleThreadExecutor();
            pool.submit(() -> {
                String line;
                try {
                    while ((line = in.readLine()) != null) System.out.println(line);
                } catch (IOException ignored) {}
            });

            var stdin = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8));
            String line;
            while ((line = stdin.readLine()) != null) {
                out.write(line); out.write("\n"); out.flush();
                if ("bye".equalsIgnoreCase(line.trim())) break;
            }
        }
    }
}
