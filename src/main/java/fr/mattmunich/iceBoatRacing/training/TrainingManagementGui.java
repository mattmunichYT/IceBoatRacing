package fr.mattmunich.iceBoatRacing.training;

import fr.mattmunich.iceBoatRacing.Main;
import fr.mattmunich.iceBoatRacing.race.Race;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.scheduler.BukkitTask;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

import static fr.mattmunich.iceBoatRacing.Messages.formatArguments;
import static fr.mattmunich.iceBoatRacing.Messages.getMessage;
import static fr.mattmunich.iceBoatRacing.Messages.getStringMessage;

/** Inventory interface for managing training sessions belonging to one race. */
public final class TrainingManagementGui implements Listener {

    private static final int PAGE_SIZE = 27;
    private static final int[] PLAYER_SLOTS = {
            9, 10, 11, 12, 13, 14, 15, 16, 17,
            18, 19, 20, 21, 22, 23, 24, 25, 26,
            27, 28, 29, 30, 31, 32, 33, 34, 35
    };

    private final Main main;
    private final TrainingManager trainingManager;
    private final Map<UUID, BukkitTask> refreshTasks = new ConcurrentHashMap<>();
    private boolean shuttingDown;

    public TrainingManagementGui(Main main, TrainingManager trainingManager) {
        this.main = main;
        this.trainingManager = trainingManager;
    }

    public void open(Player viewer, Race race) {
        if (!viewer.hasPermission(TrainingCommand.PERMISSION_MANAGE)) {
            viewer.sendMessage(getMessage("error.noPermission"));
            return;
        }
        if (main.getRaceManager().getRace(race.getName()) != race) {
            viewer.sendMessage(getMessage("race.notFound"));
            return;
        }
        openOverview(viewer, race, 0);
    }

    private void openOverview(Player viewer, Race race, int page) {
        GuiHolder holder = new GuiHolder(race, View.OVERVIEW, Math.max(0, page), null);
        Inventory inventory = Bukkit.createInventory(holder,
                54, getMessage("race.train.manage_noPrefix.title", formatArguments("race", race.getName())));
        holder.inventory = inventory;
        renderOverview(holder, viewer);
        viewer.openInventory(inventory);
        ensureRefreshTask(viewer);
    }

    private void openPlayer(Player viewer, Race race, UUID targetId, int page) {
        GuiHolder holder = new GuiHolder(race, View.PLAYER, page, targetId);
        Inventory inventory = Bukkit.createInventory(holder,
                27, getMessage("race.train.manage_noPrefix.playerTitle"));
        holder.inventory = inventory;
        renderPlayer(holder, viewer);
        viewer.openInventory(inventory);
        ensureRefreshTask(viewer);
    }

    private void openConfirmation(Player viewer, Race race, int page) {
        GuiHolder holder = new GuiHolder(race, View.CONFIRM, page, null);
        Inventory inventory = Bukkit.createInventory(holder,
                27, getMessage("race.train.manage_noPrefix.confirmTitle"));
        holder.inventory = inventory;
        renderConfirmation(holder);
        viewer.openInventory(inventory);
        ensureRefreshTask(viewer);
    }

    private void ensureRefreshTask(Player viewer) {
        refreshTasks.computeIfAbsent(viewer.getUniqueId(), ignored ->
                Bukkit.getScheduler().runTaskTimer(main, () -> refreshViewer(viewer), 20L, 20L));
    }

    private void refreshViewer(Player viewer) {
        if (!viewer.isOnline()) {
            stopViewer(viewer.getUniqueId());
            return;
        }
        Inventory top = viewer.getOpenInventory().getTopInventory();
        if (!(top.getHolder() instanceof GuiHolder holder)) {
            stopViewer(viewer.getUniqueId());
            return;
        }
        if (!viewer.hasPermission(TrainingCommand.PERMISSION_MANAGE)) {
            viewer.closeInventory();
            stopViewer(viewer.getUniqueId());
            return;
        }
        if (main.getRaceManager().getRace(holder.race.getName()) != holder.race) {
            viewer.sendMessage(getMessage("race.notFound"));
            viewer.closeInventory();
            stopViewer(viewer.getUniqueId());
            return;
        }
        switch (holder.view) {
            case OVERVIEW -> renderOverview(holder, viewer);
            case PLAYER -> renderPlayer(holder, viewer);
            case CONFIRM -> renderConfirmation(holder);
        }
    }

    private void renderOverview(GuiHolder holder, Player viewer) {
        Inventory inventory = holder.inventory;
        inventory.clear();
        holder.playerSlots.clear();
        fillDecoration(inventory, 36, 44);
        fillDecoration(inventory, 46, 48);
        fillDecoration(inventory, 51, 52);

        boolean enabled = holder.race.isTrainingEnabled();
        inventory.setItem(4, item(enabled ? Material.LIME_DYE : Material.GRAY_DYE,
                getMessage(enabled ? "race.train.manage_noPrefix.enabled" : "race.train.manage_noPrefix.disabled"),
                List.of(getMessage("race.train.manage_noPrefix.toggleTraining"))));

        List<TrainingSession> sessions = sessionsFor(holder.race);
        int pageCount = Math.max(1, (sessions.size() + PAGE_SIZE - 1) / PAGE_SIZE);
        holder.page = Math.min(holder.page, pageCount - 1);
        if (sessions.isEmpty()) {
            inventory.setItem(22, item(Material.PAPER, getMessage("race.train.manage_noPrefix.noSessions"), List.of()));
        }
        int start = holder.page * PAGE_SIZE;
        for (int i = 0; i < PAGE_SIZE && start + i < sessions.size(); i++) {
            TrainingSession session = sessions.get(start + i);
            int slot = PLAYER_SLOTS[i];
            holder.playerSlots.put(slot, session.getPlayer().getUniqueId());
            inventory.setItem(slot, sessionItem(session, viewer));
        }

        inventory.setItem(45, item(Material.ARROW, getMessage("race.train.manage_noPrefix.previous"),
                List.of(getMessage("race.train.manage_noPrefix.page", formatArguments("page", holder.page + 1, "pages", pageCount)))));
        inventory.setItem(49, item(Material.BARRIER, getMessage("race.train.manage_noPrefix.close"), List.of()));
        inventory.setItem(50, item(Material.TNT, getMessage("race.train.manage_noPrefix.endAll"),
                List.of(getMessage("race.train.manage_noPrefix.sessionCount", formatArguments("count", sessions.size())))));
        inventory.setItem(53, item(Material.ARROW, getMessage("race.train.manage_noPrefix.next"),
                List.of(getMessage("race.train.manage_noPrefix.page", formatArguments("page", holder.page + 1, "pages", pageCount)))));
    }

    private List<TrainingSession> sessionsFor(Race race) {
        return trainingManager.getActiveSessions().values().stream()
                .filter(session -> session.getRace() == race)
                .sorted(Comparator.comparing(session -> session.getPlayer().getName(), String.CASE_INSENSITIVE_ORDER))
                .toList();
    }

    private ItemStack sessionItem(TrainingSession session, Player viewer) {
        ItemStack stack = new ItemStack(Material.PLAYER_HEAD);
        SkullMeta meta = (SkullMeta) stack.getItemMeta();
        meta.setOwningPlayer(session.getPlayer());
        meta.displayName(Component.text(session.getPlayer().getName()));
        List<Component> lore = new ArrayList<>();
        lore.add(getMessage("race.train.manage_noPrefix.elapsed", formatArguments("time", elapsed(session))));
        lore.add(getMessage("race.train.manage_noPrefix.laps", formatArguments("laps", session.getLapCount())));
        lore.add(getMessage(statusKey(session)));
        OptionalLong best = trainingManager.getPersonalBest(session.getPlayer().getUniqueId(), session.getRace());
        lore.add(getMessage("race.train.manage_noPrefix.bestLap", formatArguments(
                "time", best.isPresent() ? Main.formatTime(best.getAsLong()) : getStringMessage("race.train.manage_noPrefix.none"))));
        if (viewer != null) {
            lore.add(getMessage(trainingManager.isSessionVisibleTo(viewer, session.getPlayer().getUniqueId())
                    ? "race.train.manage_noPrefix.visible" : "race.train.manage_noPrefix.hidden"));
        }
        lore.add(getMessage("race.train.manage_noPrefix.clickActions"));
        meta.lore(lore);
        stack.setItemMeta(meta);
        return stack;
    }

    private String statusKey(TrainingSession session) {
        if (session.isPreparing()) return "race.train.manage_noPrefix.status.preparing";
        if (session.isStarted()) return "race.train.manage_noPrefix.status.racing";
        if (session.getLapCount() > 0) return "race.train.manage_noPrefix.status.waitingRestart";
        return "race.train.manage_noPrefix.status.waiting";
    }

    private String elapsed(TrainingSession session) {
        long seconds = Math.max(0L, (System.currentTimeMillis() - session.getCreatedAt()) / 1000L);
        long hours = seconds / 3600;
        long minutes = (seconds % 3600) / 60;
        long remainingSeconds = seconds % 60;
        return hours > 0 ? String.format("%d:%02d:%02d", hours, minutes, remainingSeconds)
                : String.format("%02d:%02d", minutes, remainingSeconds);
    }

    private void renderPlayer(GuiHolder holder, Player viewer) {
        Inventory inventory = holder.inventory;
        inventory.clear();
        TrainingSession session = holder.targetId == null ? null : trainingManager.getSession(holder.targetId);
        if (session == null || session.getRace() != holder.race) {
            inventory.setItem(13, item(Material.BARRIER, getMessage("race.train.manage_noPrefix.sessionEnded"), List.of()));
            inventory.setItem(22, item(Material.ARROW, getMessage("race.train.manage_noPrefix.back"), List.of()));
            return;
        }

        inventory.setItem(4, sessionItem(session, viewer));
        boolean visible = trainingManager.isSessionVisibleTo(viewer, holder.targetId);
        inventory.setItem(11, item(visible ? Material.ENDER_EYE : Material.ENDER_PEARL,
                getMessage(visible ? "race.train.manage_noPrefix.hide" : "race.train.manage_noPrefix.show"),
                List.of(getMessage(visible ? "race.train.manage_noPrefix.visible" : "race.train.manage_noPrefix.hidden"))));
        inventory.setItem(15, item(Material.RED_DYE, getMessage("race.train.manage_noPrefix.endPlayer"),
                List.of(getMessage("race.train.manage_noPrefix.endPlayerLore"))));
        inventory.setItem(22, item(Material.ARROW, getMessage("race.train.manage_noPrefix.back"), List.of()));
    }

    private void renderConfirmation(GuiHolder holder) {
        Inventory inventory = holder.inventory;
        inventory.clear();
        int count = sessionsFor(holder.race).size();
        inventory.setItem(13, item(Material.TNT, getMessage("race.train.manage_noPrefix.confirmEndAll"),
                List.of(getMessage("race.train.manage_noPrefix.sessionCount", formatArguments("count", count)))));
        inventory.setItem(11, item(Material.LIME_WOOL, getMessage("race.train.manage_noPrefix.confirm"), List.of()));
        inventory.setItem(15, item(Material.RED_WOOL, getMessage("race.train.manage_noPrefix.cancel"), List.of()));
    }

    private ItemStack item(Material material, Component name, List<Component> lore) {
        ItemStack stack = new ItemStack(material);
        ItemMeta meta = stack.getItemMeta();
        meta.displayName(name);
        meta.lore(lore);
        stack.setItemMeta(meta);
        return stack;
    }

    private void fillDecoration(Inventory inventory, int from, int to) {
        ItemStack filler = item(Material.GRAY_STAINED_GLASS_PANE,
                getMessage("race.train.manage_noPrefix.decoration"), List.of());
        for (int slot = from; slot <= to; slot++) inventory.setItem(slot, filler);
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player viewer)) return;
        Inventory top = event.getView().getTopInventory();
        if (!(top.getHolder() instanceof GuiHolder holder)) return;
        event.setCancelled(true);

        if (!viewer.hasPermission(TrainingCommand.PERMISSION_MANAGE)) {
            viewer.sendMessage(getMessage("error.noPermission"));
            viewer.closeInventory();
            stopViewer(viewer.getUniqueId());
            return;
        }
        if (main.getRaceManager().getRace(holder.race.getName()) != holder.race) {
            viewer.sendMessage(getMessage("race.notFound"));
            viewer.closeInventory();
            stopViewer(viewer.getUniqueId());
            return;
        }
        if (event.getClickedInventory() != top) return;

        int slot = event.getRawSlot();
        switch (holder.view) {
            case OVERVIEW -> handleOverviewClick(viewer, holder, slot);
            case PLAYER -> handlePlayerClick(viewer, holder, slot);
            case CONFIRM -> handleConfirmClick(viewer, holder, slot);
        }
    }

    private void handleOverviewClick(Player viewer, GuiHolder holder, int slot) {
        if (slot == 4) {
            trainingManager.setTrainingEnabled(holder.race, !holder.race.isTrainingEnabled());
            viewer.sendMessage(getMessage(holder.race.isTrainingEnabled()
                    ? "race.train.manage_noPrefix.enabledNotice" : "race.train.manage_noPrefix.disabledNotice"));
            renderOverview(holder, viewer);
        } else if (slot == 45 && holder.page > 0) {
            renderOverviewPage(viewer, holder, holder.page - 1);
        } else if (slot == 53) {
            int pageCount = Math.max(1, (sessionsFor(holder.race).size() + PAGE_SIZE - 1) / PAGE_SIZE);
            if (holder.page + 1 < pageCount) renderOverviewPage(viewer, holder, holder.page + 1);
        } else if (slot == 50) {
            openConfirmation(viewer, holder.race, holder.page);
        } else if (slot == 49) {
            viewer.closeInventory();
        } else {
            UUID targetId = holder.playerSlots.get(slot);
            if (targetId != null) {
                TrainingSession current = trainingManager.getSession(targetId);
                if (current != null && current.getRace() == holder.race) {
                    openPlayer(viewer, holder.race, targetId, holder.page);
                } else {
                    renderOverview(holder, viewer);
                }
            }
        }
    }

    private void renderOverviewPage(Player viewer, GuiHolder holder, int page) {
        openOverview(viewer, holder.race, page);
    }

    private void handlePlayerClick(Player viewer, GuiHolder holder, int slot) {
        TrainingSession session = holder.targetId == null ? null : trainingManager.getSession(holder.targetId);
        if (session == null || session.getRace() != holder.race) {
            viewer.sendMessage(getMessage("race.train.manage_noPrefix.sessionEnded"));
            openOverview(viewer, holder.race, holder.page);
            return;
        }
        if (slot == 11) {
            boolean show = !trainingManager.isSessionVisibleTo(viewer, holder.targetId);
            boolean changed = trainingManager.setSessionVisibleTo(viewer, holder.targetId, show);
            if (!changed) viewer.sendMessage(getMessage("race.train.manage_noPrefix.cannotToggleSelf"));
            renderPlayer(holder, viewer);
        } else if (slot == 15) {
            trainingManager.endTraining(holder.targetId, holder.race);
            viewer.sendMessage(getMessage("race.train.manage_noPrefix.playerEnded"));
            openOverview(viewer, holder.race, holder.page);
        } else if (slot == 22) {
            openOverview(viewer, holder.race, holder.page);
        }
    }

    private void handleConfirmClick(Player viewer, GuiHolder holder, int slot) {
        if (slot == 11) {
            int ended = trainingManager.endAllTraining(holder.race);
            viewer.sendMessage(getMessage("race.train.manage_noPrefix.allEnded", formatArguments("count", ended)));
            openOverview(viewer, holder.race, 0);
        } else if (slot == 15) {
            openOverview(viewer, holder.race, holder.page);
        }
    }

    @EventHandler
    public void onInventoryDrag(InventoryDragEvent event) {
        if (!(event.getView().getTopInventory().getHolder() instanceof GuiHolder)) return;
        event.setCancelled(true);
        if (event.getWhoClicked() instanceof Player viewer
                && !viewer.hasPermission(TrainingCommand.PERMISSION_MANAGE)) {
            viewer.sendMessage(getMessage("error.noPermission"));
            viewer.closeInventory();
            stopViewer(viewer.getUniqueId());
        }
    }

    @EventHandler
    public void onInventoryClose(InventoryCloseEvent event) {
        if (!(event.getPlayer() instanceof Player player)
                || !(event.getView().getTopInventory().getHolder() instanceof GuiHolder)) return;
        if (shuttingDown) return;
        Bukkit.getScheduler().runTask(main, () -> {
            if (player.isOnline() && player.getOpenInventory().getTopInventory().getHolder() instanceof GuiHolder) return;
            stopViewer(player.getUniqueId());
        });
    }

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        stopViewer(event.getPlayer().getUniqueId());
    }

    private void stopViewer(UUID viewerId) {
        BukkitTask task = refreshTasks.remove(viewerId);
        if (task != null) task.cancel();
        trainingManager.clearViewerVisibility(viewerId);
    }

    /** Stops refresh tasks and clears all temporary visibility overrides during plugin shutdown. */
    public void cleanupAll() {
        shuttingDown = true;
        for (UUID viewerId : new ArrayList<>(refreshTasks.keySet())) {
            stopViewer(viewerId);
            Player viewer = Bukkit.getPlayer(viewerId);
            if (viewer != null && viewer.getOpenInventory().getTopInventory().getHolder() instanceof GuiHolder) {
                viewer.closeInventory();
            }
        }
    }

    private enum View { OVERVIEW, PLAYER, CONFIRM }

    private static final class GuiHolder implements InventoryHolder {
        private final Race race;
        private final View view;
        private final UUID targetId;
        private final Map<Integer, UUID> playerSlots = new HashMap<>();
        private Inventory inventory;
        private int page;

        private GuiHolder(Race race, View view, int page, UUID targetId) {
            this.race = race;
            this.view = view;
            this.page = page;
            this.targetId = targetId;
        }

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }
}
