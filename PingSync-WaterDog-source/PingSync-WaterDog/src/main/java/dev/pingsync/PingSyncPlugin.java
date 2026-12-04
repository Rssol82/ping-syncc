package dev.pingsync;

import dev.waterdog.waterdogpe.player.ProxiedPlayer;
import dev.waterdog.waterdogpe.plugin.Plugin;
import dev.waterdog.waterdogpe.utils.config.Configuration;

import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

public class PingSyncPlugin extends Plugin {

    // نقسم الحزم عشان ما تتعدى حجم UDP آمن
    private static final int MAX_PLAYERS_PER_PACKET = 30;

    private DatagramSocket socket;
    private final List<InetSocketAddress> targets = new ArrayList<>();
    private String secret;

    @Override
    public void onEnable() {
        this.saveResource("config.yml");
        Configuration config = this.getConfig();

        this.secret = config.getString("secret", "");
        int interval = Math.max(1, config.getInt("interval-ticks", 20));

        for (String target : config.getStringList("targets")) {
            String[] parts = target.split(":");
            if (parts.length != 2) {
                this.getLogger().warning("Invalid target (use host:port): " + target);
                continue;
            }
            try {
                this.targets.add(new InetSocketAddress(InetAddress.getByName(parts[0].trim()), Integer.parseInt(parts[1].trim())));
            } catch (Exception e) {
                this.getLogger().warning("Invalid target " + target + ": " + e.getMessage());
            }
        }

        if (this.targets.isEmpty()) {
            this.getLogger().error("No valid targets in config.yml");
            return;
        }

        try {
            this.socket = new DatagramSocket();
        } catch (Exception e) {
            this.getLogger().error("Could not open UDP socket: " + e.getMessage());
            return;
        }

        this.getProxy().getScheduler().scheduleRepeating(this::sendPings, interval);
        this.getLogger().info("PingSync sending to " + this.targets.size() + " target(s)");
    }

    @Override
    public void onDisable() {
        if (this.socket != null) {
            this.socket.close();
        }
    }

    private void sendPings() {
        List<ProxiedPlayer> players = new ArrayList<>(this.getProxy().getPlayers().values());
        for (int i = 0; i < players.size(); i += MAX_PLAYERS_PER_PACKET) {
            List<ProxiedPlayer> chunk = players.subList(i, Math.min(players.size(), i + MAX_PLAYERS_PER_PACKET));
            byte[] data = this.buildJson(chunk).getBytes(StandardCharsets.UTF_8);
            for (InetSocketAddress target : this.targets) {
                try {
                    this.socket.send(new DatagramPacket(data, data.length, target));
                } catch (Exception e) {
                    this.getLogger().debug("Send failed to " + target + ": " + e.getMessage());
                }
            }
        }
    }

    private String buildJson(List<ProxiedPlayer> players) {
        StringBuilder sb = new StringBuilder();
        sb.append("{\"k\":\"").append(escape(this.secret)).append("\",\"p\":{");
        boolean first = true;
        for (ProxiedPlayer player : players) {
            if (!first) sb.append(',');
            first = false;
            sb.append('"').append(escape(player.getName())).append("\":").append(player.getPing());
        }
        return sb.append("}}").toString();
    }

    private static String escape(String s) {
        StringBuilder sb = new StringBuilder();
        for (char c : s.toCharArray()) {
            switch (c) {
                case '"' -> sb.append("\\\"");
                case '\\' -> sb.append("\\\\");
                default -> {
                    if (c < 0x20) sb.append(String.format("\\u%04x", (int) c));
                    else sb.append(c);
                }
            }
        }
        return sb.toString();
    }
}
