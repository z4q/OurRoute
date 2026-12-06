package my.ourtech.trafficprobe;

import android.app.Activity;
import android.net.ConnectivityManager;
import android.net.LinkProperties;
import android.net.Network;
import android.os.Bundle;
import android.widget.TextView;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/** Manual test fixture. Displays the observed IPv4 and IPv6 exits; not shipped in OurRoute. */
public final class ProbeActivity extends Activity {
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        TextView text = new TextView(this);
        text.setTextSize(20);
        text.setPadding(32, 120, 32, 32);
        text.setText("Checking…");
        setContentView(text);
        new Thread(() -> {
            String ipv4 = bounded(() -> fetch("https://api4.ipify.org/"));
            String ipv6 = bounded(() -> fetch("https://api6.ipify.org/"));
            String dns = activeDns();
            String lookup = bounded(() -> java.net.InetAddress.getAllByName("example.com").length > 0 ? "ok" : "unavailable");
            String result = "IPv4: " + ipv4 + "\nIPv6: " + ipv6 + "\nDNS: " + dns + "\nDNS lookup: " + lookup;
            runOnUiThread(() -> text.setText(result));
        }).start();
    }
    private String bounded(Callable<String> request) {
        java.util.concurrent.ExecutorService executor = Executors.newSingleThreadExecutor(r -> {
            Thread thread = new Thread(r, "probe-request");
            thread.setDaemon(true);
            return thread;
        });
        try { return executor.submit(request).get(7, TimeUnit.SECONDS); }
        catch (Exception e) { return "unavailable"; }
        finally { executor.shutdownNow(); }
    }
    private String activeDns() {
        ConnectivityManager manager = getSystemService(ConnectivityManager.class);
        Network network = manager.getActiveNetwork();
        LinkProperties properties = network == null ? null : manager.getLinkProperties(network);
        if (properties == null) return "unavailable";
        java.util.List<String> addresses = new java.util.ArrayList<>();
        for (java.net.InetAddress address : properties.getDnsServers()) addresses.add(address.getHostAddress());
        return android.text.TextUtils.join(",", addresses);
    }
    private String fetch(String url) {
        HttpURLConnection connection = null;
        try {
            connection = (HttpURLConnection) new URL(url).openConnection();
            connection.setConnectTimeout(10000);
            connection.setReadTimeout(10000);
            try (java.io.InputStream in = connection.getInputStream();
                 java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream()) {
                byte[] buffer = new byte[128];
                for (int n; (n = in.read(buffer)) != -1;) {
                    out.write(buffer, 0, n);
                    if (out.size() > 128) return "invalid response";
                }
                return new String(out.toByteArray(), StandardCharsets.UTF_8).trim();
            }
        } catch (Exception e) { return "unavailable"; }
        finally { if (connection != null) connection.disconnect(); }
    }
}
