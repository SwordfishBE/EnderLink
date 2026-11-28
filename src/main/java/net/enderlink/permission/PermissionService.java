package net.enderlink.permission;

import net.enderlink.EnderLinkMod;
import net.enderlink.config.CommandAccessMode;
import net.enderlink.config.EnderLinkConfig;
import net.fabricmc.fabric.api.permission.v1.PermissionContextOwner;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;

public final class PermissionService {
    private static final int LIMIT_SCAN_MAX = 256;

    public boolean canUse(ServerPlayer player) {
        if (!isLuckPermsActive()) {
            return true;
        }

        return hasAdmin(player) || check((PermissionContextOwner) player, "use");
    }

    public boolean canRun(CommandSourceStack source, ManagedAction action) {
        if (action == ManagedAction.RELOAD) {
            if (isLuckPermsActive()) {
                return hasAdmin(source) || check((PermissionContextOwner) source, "reload");
            }
            return hasAdmin(source);
        }

        if (isLuckPermsActive()) {
            return hasAdmin(source) || check((PermissionContextOwner) source, action.permissionNode());
        }

        return switch (action) {
            case ADD -> hasAccessMode(source, EnderLinkConfig.get().addAccess);
            case LINK -> hasAccessMode(source, EnderLinkConfig.get().linkAccess);
            case UNLINK -> hasAccessMode(source, EnderLinkConfig.get().unlinkAccess);
            case REMOVE -> hasAccessMode(source, EnderLinkConfig.get().removeAccess);
            case RENAME -> hasAccessMode(source, EnderLinkConfig.get().renameAccess);
            case LIST -> hasAccessMode(source, EnderLinkConfig.get().listAccess);
            case INFO -> hasAccessMode(source, EnderLinkConfig.get().infoAccess);
            case RELOAD -> hasAdmin(source);
        };
    }

    public boolean hasAdmin(ServerPlayer player) {
        if (isLuckPermsActive()) {
            return check((PermissionContextOwner) player, "admin");
        }
        return player.createCommandSourceStack().permissions().hasPermission(net.minecraft.server.permissions.Permissions.COMMANDS_GAMEMASTER);
    }

    public boolean hasAdmin(CommandSourceStack source) {
        if (isLuckPermsActive()) {
            return check((PermissionContextOwner) source, "admin");
        }
        return source.permissions().hasPermission(net.minecraft.server.permissions.Permissions.COMMANDS_GAMEMASTER);
    }

    public int getPadLimit(ServerPlayer player) {
        return resolveLimit(player, EnderLinkConfig.get().maxPadsPerPlayer, "limit.blocks.");
    }

    public int getLinkLimit(ServerPlayer player) {
        return resolveLimit(player, EnderLinkConfig.get().maxLinksPerPlayer, "limit.links.");
    }

    public boolean isLuckPermsActive() {
        return EnderLinkConfig.get().luckPerms && FabricLoader.getInstance().isModLoaded("luckperms");
    }

    private boolean hasAccessMode(CommandSourceStack source, CommandAccessMode accessMode) {
        return accessMode == CommandAccessMode.EVERYONE || hasAdmin(source);
    }

    private int resolveLimit(ServerPlayer player, int fallbackLimit, String prefix) {
        if (!isLuckPermsActive()) {
            return fallbackLimit;
        }

        if (hasAdmin(player) || check((PermissionContextOwner) player, prefix + "unlimited")) {
            return Integer.MAX_VALUE;
        }

        int effectiveLimit = fallbackLimit;
        int maxToScan = Math.max(fallbackLimit, LIMIT_SCAN_MAX);
        for (int current = maxToScan; current > fallbackLimit; current--) {
            if (check((PermissionContextOwner) player, prefix + current)) {
                effectiveLimit = current;
                break;
            }
        }

        return effectiveLimit;
    }

    private static boolean check(PermissionContextOwner source, String path) {
        return source.checkPermission(Identifier.fromNamespaceAndPath(EnderLinkMod.MOD_ID, path), false);
    }

    public enum ManagedAction {
        ADD("add"),
        LINK("link"),
        UNLINK("unlink"),
        REMOVE("remove"),
        RENAME("rename"),
        LIST("list"),
        INFO("info"),
        RELOAD("reload");

        private final String permissionNode;

        ManagedAction(String permissionNode) {
            this.permissionNode = permissionNode;
        }

        public String permissionNode() {
            return permissionNode;
        }
    }
}
