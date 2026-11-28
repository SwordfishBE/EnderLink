package net.enderlink;

import net.enderlink.config.EnderLinkConfig;
import net.enderlink.data.TeleportPadStore;
import net.enderlink.permission.PermissionService;
import net.enderlink.service.TeleportService;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.fabricmc.fabric.api.permission.v1.PermissionContext;
import net.fabricmc.fabric.api.permission.v1.PermissionContextOwner;
import net.fabricmc.fabric.api.permission.v1.PermissionEvents;
import net.fabricmc.fabric.api.permission.v1.PermissionNode;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Map;

public class MoonriseCompatibilityTests {
    private static int assertions;

    @GameTest(maxTicks = 200)
    public void compatibility(GameTestHelper h) throws Exception {
        assertions = 0;
        boolean expected = Boolean.getBoolean("enderlink.compat.moonrise");
        var moonrise = FabricLoader.getInstance().getModContainer("moonrise");
        check(h, moonrise.isPresent() == expected, "Requested baseline/Moonrise runtime is loaded");
        if (expected) check(h, moonrise.orElseThrow().getMetadata().getVersion().getFriendlyString().equals("1.2.1+e53de7f"),
            "Moonrise artifact version matches");
        check(h, !FabricLoader.getInstance().isModLoaded("c2me"), "C2ME is absent");
        var originalConfig = EnderLinkConfig.get();
        var config = EnderLinkConfig.loadForEditing();
        field(EnderLinkConfig.class, "instance").set(null, config);
        config.chargeTicks = 2;
        config.luckPerms = false;
        config.safetyEnabled = true;
        config.particlesEnabled = true;
        var level = h.getLevel();
        var server = level.getServer();
        var player = h.makeMockServerPlayerInLevel();
        checkPermissionBridge(h, player);
        player.setNoGravity(true);
        var store = new TeleportPadStore();
        store.load(server);
        // GameTest reuses its run directory; remove only old fixtures in this test world.
        for (var oldPad : store.getAllPads()) store.removePad(oldPad.name);
        var service = new TeleportService(store, new PermissionService());
        Method handle = TeleportService.class.getDeclaredMethod("handlePlayer", ServerPlayer.class, long.class);
        handle.setAccessible(true);
        h.runBeforeTestEnd(() -> {
            service.clear();
            store.close();
            try { field(EnderLinkConfig.class, "instance").set(null, originalConfig); }
            catch (Exception exception) { throw new RuntimeException(exception); }
            server.getPlayerList().remove(player);
        });

        BlockPos source = h.absolutePos(new BlockPos(1, 1, 1));
        BlockPos target = h.absolutePos(new BlockPos(6, 1, 1));
        level.setBlockAndUpdate(source, Blocks.GOLD_BLOCK.defaultBlockState());
        level.setBlockAndUpdate(target, Blocks.LAPIS_BLOCK.defaultBlockState());
        level.setBlockAndUpdate(target.above(), Blocks.AIR.defaultBlockState());
        level.setBlockAndUpdate(target.above(2), Blocks.AIR.defaultBlockState());
        var a = store.createPad(player.getUUID(), level.dimension().identifier().toString(), source);
        var b = store.createPad(player.getUUID(), level.dimension().identifier().toString(), target);
        store.linkPads(a.name, b.name);
        Vec3 origin = Vec3.atBottomCenterOf(source.above());
        Vec3 landing = Vec3.atBottomCenterOf(target.above());
        player.snapTo(origin);
        player.setShiftKeyDown(true);
        handle.invoke(service, player, 10L);
        check(h, player.position().distanceToSqr(origin) < 0.001 && map(service, "pendingTeleports").size() == 1,
            "Sneaking starts warmup without moving the player");
        handle.invoke(service, player, 12L);
        check(h, player.position().distanceToSqr(landing) < 0.001, "Charged teleport arrives at the linked pad");
        check(h, player.getDeltaMovement().lengthSqr() == 0, "Arrival resets movement");
        check(h, map(service, "arrivalParticleEffects").size() == 1, "Arrival effect is queued");
        handle.invoke(service, player, 13L);
        check(h, map(service, "pendingTeleports").isEmpty(), "Arrival lock prevents immediate bounce-back");
        player.setShiftKeyDown(false);
        handle.invoke(service, player, 14L);
        player.setShiftKeyDown(true);
        handle.invoke(service, player, 15L);
        handle.invoke(service, player, 17L);
        check(h, player.position().distanceToSqr(origin) < 0.001, "Releasing sneak permits the return teleport");

        service.clear();
        handle.invoke(service, player, 20L);
        player.snapTo(origin.add(0.2, 0, 0));
        handle.invoke(service, player, 22L);
        check(h, map(service, "pendingTeleports").isEmpty()
            && player.position().distanceToSqr(landing) > 1, "Movement cancels warmup");

        service.clear();
        player.snapTo(origin);
        level.setBlockAndUpdate(target.above(), Blocks.STONE.defaultBlockState());
        handle.invoke(service, player, 30L);
        handle.invoke(service, player, 32L);
        check(h, player.position().distanceToSqr(origin) < 0.001, "Solid destination is rejected");
        level.setBlockAndUpdate(target.above(), Blocks.WATER.defaultBlockState());
        service.clear();
        handle.invoke(service, player, 40L);
        handle.invoke(service, player, 42L);
        check(h, player.position().distanceToSqr(origin) < 0.001, "Fluid destination is rejected");
        level.setBlockAndUpdate(target.above(), net.minecraft.core.registries.BuiltInRegistries.BLOCK
            .getValue(net.minecraft.resources.Identifier.parse("minecraft:white_carpet")).defaultBlockState());
        service.clear();
        handle.invoke(service, player, 50L);
        handle.invoke(service, player, 52L);
        check(h, player.position().distanceToSqr(landing.add(0, 0.0625, 0)) < 0.001,
            "Carpet landing uses the correct collision-safe height");

        config.particlesEnabled = false;
        service.onServerTick(server);
        check(h, map(service, "arrivalParticleEffects").isEmpty(), "Disabled effects release queued state");
        config.particlesEnabled = true;
        service.clear();
        player.snapTo(origin);
        handle.invoke(service, player, 60L);
        config.allowedDimensions = java.util.List.of("minecraft:the_end");
        handle.invoke(service, player, 62L);
        check(h, player.position().distanceToSqr(origin) < 0.001, "Dimension policy is rechecked after warmup");
        config.allowedDimensions = java.util.List.of("minecraft:overworld", "minecraft:the_nether", "minecraft:the_end");

        BlockPos remote = new BlockPos(-160000, 100, 160000);
        check(h, level.getChunkSource().getChunkNow(remote.getX() >> 4, remote.getZ() >> 4) == null,
            "Remote pad fixture really starts in an unloaded chunk");
        var unloaded = store.createPad(player.getUUID(), level.dimension().identifier().toString(), remote);
        store.validateConfiguredPads(server);
        check(h, store.getPadByName(unloaded.name) != null, "Maintenance preserves unloaded pads");
        check(h, level.getChunkSource().getChunkNow(remote.getX() >> 4, remote.getZ() >> 4) == null,
            "Maintenance never loads the remote chunk");
        store.unlinkPads(a.name, b.name);
        store.linkPads(a.name, unloaded.name);
        service.clear();
        handle.invoke(service, player, 70L);
        handle.invoke(service, player, 72L);
        check(h, player.position().distanceToSqr(origin) < 0.001,
            "Cold invalid destination is loaded and rejected without teleporting or crashing");
        check(h, level.getChunkSource().getChunkNow(remote.getX() >> 4, remote.getZ() >> 4) != null,
            "Teleport destination validation actually exercised cold chunk loading");

        var nether = server.getLevel(Level.NETHER);
        check(h, nether != null, "Nether dimension is available for cross-dimension test");
        BlockPos netherTarget = new BlockPos(32, 120, 32);
        nether.setBlockAndUpdate(netherTarget, Blocks.GOLD_BLOCK.defaultBlockState());
        nether.setBlockAndUpdate(netherTarget.above(), Blocks.AIR.defaultBlockState());
        nether.setBlockAndUpdate(netherTarget.above(2), Blocks.AIR.defaultBlockState());
        var n = store.createPad(player.getUUID(), "minecraft:the_nether", netherTarget);
        store.unlinkPads(a.name, unloaded.name);
        store.linkPads(a.name, n.name);
        service.clear();
        handle.invoke(service, player, 80L);
        handle.invoke(service, player, 82L);
        check(h, player.level() == nether && player.position().distanceToSqr(Vec3.atBottomCenterOf(netherTarget.above())) < 0.001,
            "Cross-dimension teleport arrives safely in Nether");
        player.setShiftKeyDown(false);
        handle.invoke(service, player, 83L);
        player.setShiftKeyDown(true);
        handle.invoke(service, player, 84L);
        handle.invoke(service, player, 86L);
        check(h, player.level() == level && player.position().distanceToSqr(origin) < 0.001,
            "Cross-dimension return arrives on original pad; actual=" + player.position()
                + " expected=" + origin + " level=" + player.level().dimension()
                + " pending=" + map(service, "pendingTeleports") + " failures=" + map(service, "failedInteractionLocks"));
        service.removePlayer(player.getUUID());
        for (String name : java.util.List.of("pendingTeleports", "arrivalLocks", "failedInteractionLocks", "arrivalParticleEffects")) {
            check(h, map(service, name).isEmpty(), "Player cleanup releases " + name);
        }
        EnderLinkMod.LOGGER.info("ENDERLINK_COMPAT_PASSED assertions={} moonrise={}", assertions, expected);
        h.succeed();
    }

    private static void checkPermissionBridge(GameTestHelper h, ServerPlayer player) throws Exception {
        var check = PermissionService.class.getDeclaredMethod("check", PermissionContextOwner.class, String.class);
        check.setAccessible(true);
        var source = player.createCommandSourceStack();
        check(h, !(boolean) check.invoke(null, player, "use"), "Undefined player permission is denied");
        check(h, !(boolean) check.invoke(null, source, "reload"), "Undefined command permission is denied");
        var uuid = player.getUUID();
        PermissionEvents.ON_REQUEST.register(new PermissionEvents.OnRequest() {
            @Override
            public <T> T handlePermissionRequest(PermissionContext context, PermissionNode<T> node) {
                if (!uuid.equals(context.uuid())) return null;
                return switch (node.key().toString()) {
                    case "enderlink:use", "enderlink:reload" -> node.cast(true);
                    default -> null;
                };
            }
        });
        check(h, (boolean) check.invoke(null, player, "use"), "Fabric permission provider can grant player access");
        check(h, (boolean) check.invoke(null, source, "reload"), "Fabric permission provider can grant command access");
    }

    private static Field field(Class<?> owner, String name) throws Exception {
        Field field = owner.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    private static Map<?, ?> map(Object owner, String name) throws Exception {
        return (Map<?, ?>) field(owner.getClass(), name).get(owner);
    }

    private static void check(GameTestHelper h, boolean condition, String message) {
        h.assertTrue(condition, message);
        assertions++;
        EnderLinkMod.LOGGER.info("COMPAT PASS: {}", message);
    }
}
