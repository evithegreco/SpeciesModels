package smp.speciesmodels;

import kr.toxicity.model.api.BetterModel;
import kr.toxicity.model.api.animation.AnimationModifier;
import kr.toxicity.model.api.bukkit.platform.BukkitAdapter;
import kr.toxicity.model.api.tracker.EntityTracker;
import org.bukkit.Color;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Species is read from scoreboard tags (/tag <player> add sp_cat ...), which the
 * SpeciesSMP-Effects datapack already sets for the three named players.
 *
 * Every second we re-attach the model, so it comes back after death, respawn,
 * dimension change, etc. (BetterModel removes it in those cases).
 */
public final class SpeciesModels extends JavaPlugin implements Listener {

    /** tag -> BetterModel model name (file name in plugins/BetterModel/models without .bbmodel) */
    private static final Map<String, String> MODELS = new LinkedHashMap<>();
    static {
        MODELS.put("sp_cat", "sp_cat");
        MODELS.put("sp_polar_bear", "sp_polar_bear");
        MODELS.put("sp_turtle", "sp_turtle");
    }

    private record Active(String model, EntityTracker tracker) {}
    private final Map<UUID, Active> active = new ConcurrentHashMap<>();

    @Override public void onEnable() {
        getServer().getPluginManager().registerEvents(this, this);
        getServer().getScheduler().runTaskTimer(this, this::sync, 40L, 20L);
        getServer().getScheduler().runTaskTimer(this, this::enderParticles, 40L, 4L);
    }

    @Override public void onDisable() {
        active.values().forEach(a -> close(a.tracker()));
        active.clear();
    }

    private void sync() {
        for (Player p : getServer().getOnlinePlayers()) syncPlayer(p);
    }

    private void syncPlayer(Player p) {
        if (!p.isOnline() || p.isDead()) return;

        String want = null;
        for (var e : MODELS.entrySet()) {
            if (p.getScoreboardTags().contains(e.getKey())) { want = e.getValue(); break; }
        }

        Active cur = active.get(p.getUniqueId());

        // Tag removed or species changed: drop the old model.
        if (cur != null && !cur.model().equals(want)) {
            close(cur.tracker());
            active.remove(p.getUniqueId());
            cur = null;
        }
        if (want == null) return;

        try {
            // getOrCreate returns the existing tracker if the model is still
            // attached, and makes a new one if BetterModel dropped it.
            final String model = want;
            EntityTracker t = BetterModel.model(model)
                    .map(r -> r.getOrCreate(BukkitAdapter.adapt(p)))
                    .orElse(null);
            if (t == null) {
                getLogger().warning("Model not loaded: " + model + " (run /bettermodel reload)");
                return;
            }
            boolean isNew = cur == null || cur.tracker() != t;
            if (isNew) showOriginalPlayer(t);
            if (isNew && model.equals("sp_cat")) t.animate("idle", AnimationModifier.DEFAULT);
            active.put(p.getUniqueId(), new Active(model, t));
        } catch (Throwable ex) {
            getLogger().warning("Could not attach " + want + " to " + p.getName() + ": " + ex);
        }
    }

    /**
     * By default BetterModel hides the real player (skin) and shows only the model.
     * For add-ons like ears/tails we want BOTH, so set hideOption to SHOW.
     * Done with reflection so it compiles whatever package EntityHideOption lives in.
     */
    private void showOriginalPlayer(EntityTracker t) {
        try {
            for (var m : t.getClass().getMethods()) {
                if (m.getName().equals("hideOption") && m.getParameterCount() == 1) {
                    Class<?> type = m.getParameterTypes()[0];
                    if (type.isEnum()) {
                        @SuppressWarnings({"unchecked", "rawtypes"})
                        Object show = Enum.valueOf((Class) type, "SHOW");
                        m.invoke(t, show);
                        return;
                    }
                }
            }
            getLogger().warning("hideOption not found on EntityTracker; player skin stays hidden");
        } catch (Throwable ex) {
            getLogger().warning("Could not show original player: " + ex);
        }
    }

    private void close(EntityTracker t) {
        try { t.close(); } catch (Throwable ignored) {}
    }

    private void enderParticles() {
        for (Player p : getServer().getOnlinePlayers()) {
            if (!p.getScoreboardTags().contains("sp_enderman") || p.getGameMode() == GameMode.SPECTATOR) continue;
            Location l = p.getLocation().add(0, 1, 0);
            p.getWorld().spawnParticle(Particle.PORTAL, l, 4, 0.35, 0.8, 0.35, 0.4);
            p.getWorld().spawnParticle(Particle.DUST, l, 2, 0.35, 0.8, 0.35, 0,
                    new Particle.DustOptions(Color.fromRGB(153, 26, 242), 1.0f));
        }
    }

    private void reset(Player p) {
        Active a = active.remove(p.getUniqueId());
        if (a != null) close(a.tracker());
    }

    private void resyncSoon(Player p) {
        getServer().getScheduler().runTaskLater(this, () -> syncPlayer(p), 10L);
    }

    @EventHandler public void onQuit(PlayerQuitEvent e) { reset(e.getPlayer()); }
    @EventHandler public void onDeath(PlayerDeathEvent e) { reset(e.getEntity()); }
    @EventHandler public void onRespawn(PlayerRespawnEvent e) { reset(e.getPlayer()); resyncSoon(e.getPlayer()); }
    @EventHandler public void onWorld(PlayerChangedWorldEvent e) { reset(e.getPlayer()); resyncSoon(e.getPlayer()); }
}
