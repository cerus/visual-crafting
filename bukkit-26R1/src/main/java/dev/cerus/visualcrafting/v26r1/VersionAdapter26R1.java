package dev.cerus.visualcrafting.v26r1;

import com.mojang.math.Transformation;
import dev.cerus.visualcrafting.api.config.Config;
import dev.cerus.visualcrafting.api.version.FakeItemDisplay;
import dev.cerus.visualcrafting.api.version.FakeMap;
import dev.cerus.visualcrafting.api.version.Feature;
import dev.cerus.visualcrafting.api.version.VersionAdapter;
import io.netty.channel.ChannelDuplexHandler;
import io.netty.channel.ChannelHandlerContext;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumSet;
import java.util.UUID;
import java.util.function.BiConsumer;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;
import net.minecraft.network.protocol.game.ClientboundMapItemDataPacket;
import net.minecraft.network.protocol.game.ClientboundRemoveEntitiesPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket;
import net.minecraft.network.protocol.game.ServerboundInteractPacket;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.network.ServerCommonPacketListenerImpl;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.level.saveddata.maps.MapId;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;
import net.minecraft.world.phys.Vec3;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Rotation;
import org.bukkit.block.BlockFace;
import org.bukkit.craftbukkit.entity.CraftPlayer;
import org.bukkit.craftbukkit.inventory.CraftItemStack;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

public class VersionAdapter26R1 extends VersionAdapter {

    private Config config;
    private BiConsumer<Player, Integer> entityClickCallback;
    private int nextEntityId;
    private int nextMapId;
    private Field netManField;

    private Connection getNetworkManager(final ServerCommonPacketListenerImpl b) {
        try {
            if (this.netManField == null) {
                this.netManField = ServerCommonPacketListenerImpl.class.getDeclaredField("connection");
                this.netManField.setAccessible(true);
            }
            return (Connection) this.netManField.get(b);
        } catch (final NoSuchFieldException | IllegalAccessException e) {
            throw new RuntimeException(e);
        }
    }

    @Override
    public void init(final Config config, final BiConsumer<Player, Integer> entityClickCallback) {
        this.config = config;
        this.entityClickCallback = entityClickCallback;
        this.nextEntityId = config.entityIdRangeMin();
        this.nextMapId = config.mapIdRangeMin();
    }

    @Override
    public void inject(final Player player) {
        if (this.config.enablePacketListening()) {
            final Connection netMan = this.getNetworkManager(((CraftPlayer) player).getHandle().connection);
            netMan.channel.pipeline()
                    .addBefore("packet_handler", "visual_crafting", new ChannelDuplexHandler() {
                        @Override
                        public void channelRead(final ChannelHandlerContext ctx, final Object msg) throws Exception {
                            if (msg instanceof final net.minecraft.network.protocol.game.ServerboundInteractPacket useEntity) {
                                VersionAdapter26R1.this.handlePacketIn(player, useEntity);
                            }
                            super.channelRead(ctx, msg);
                        }
                    });
        }
    }

    private void handlePacketIn(final Player player, final ServerboundInteractPacket packet) {
        this.entityClickCallback.accept(player, packet.entityId());
    }

    @Override
    public int spawnItemFrame(final Location location, final BlockFace direction) {
        final int eid = this.getNewEntityId();
        ClientboundAddEntityPacket packet = new ClientboundAddEntityPacket(
                eid,
                UUID.randomUUID(),
                location.getBlockX(),
                location.getBlockY(),
                location.getBlockZ(),
                direction == BlockFace.DOWN ? 90 : direction == BlockFace.UP ? -90 : 0,
                switch (direction) {
                    case NORTH -> -180;
                    case EAST -> -90;
                    case WEST -> 90;
                    default -> 0;
                },
                EntityTypes.ITEM_FRAME,
                switch (direction) {
                    case UP -> 1;
                    case NORTH -> 2;
                    case SOUTH -> 3;
                    case WEST -> 4;
                    case EAST -> 5;
                    default -> 0;
                },
                new Vec3(0, 0, 0),
                switch (direction) {
                    case NORTH -> -180;
                    case EAST -> -90;
                    case WEST -> 90;
                    default -> 0;
                }
        );
        Bukkit.getOnlinePlayers().forEach(player -> this.sendPacket(player, packet));
        return eid;
    }

    @Override
    public int spawnItemDisplay(final FakeItemDisplay itemDisplay) {
        final int eid = this.getNewEntityId();
        final ClientboundAddEntityPacket packet = new ClientboundAddEntityPacket(
                eid,
                UUID.randomUUID(),
                itemDisplay.getLocation().getBlockX(),
                itemDisplay.getLocation().getBlockY(),
                itemDisplay.getLocation().getBlockZ(),
                0,
                0,
                EntityTypes.ITEM_DISPLAY,
                0,
                new Vec3(0, 0, 0),
                0
        );
        Bukkit.getOnlinePlayers().forEach(player -> this.sendPacket(player, packet));
        return eid;
    }

    @Override
    public void updateItemFrame(final int frameId, final ItemStack itemStack, final Rotation rotation, final boolean invisible) {
        final ClientboundSetEntityDataPacket packet = new ClientboundSetEntityDataPacket(frameId, Arrays.asList(
                new SynchedEntityData.DataValue<>(9, EntityDataSerializers.ITEM_STACK, CraftItemStack.asNMSCopy(itemStack)),
                new SynchedEntityData.DataValue(10, EntityDataSerializers.INT, rotation.ordinal()),
                new SynchedEntityData.DataValue(0, EntityDataSerializers.BYTE, (byte) (invisible ? 0x20 : 0))
        ));
        Bukkit.getOnlinePlayers().forEach(player -> this.sendPacket(player, packet));
    }

    @Override
    public void updateItemDisplay(final int displayId, final FakeItemDisplay itemDisplay) {
        final Transformation nmsTransf = new Transformation(itemDisplay.getTransformationMatrix());
        final ClientboundSetEntityDataPacket packet = new ClientboundSetEntityDataPacket(displayId, Arrays.asList(
                new SynchedEntityData.DataValue(11, EntityDataSerializers.VECTOR3, nmsTransf.translation()),
                new SynchedEntityData.DataValue(12, EntityDataSerializers.VECTOR3, nmsTransf.scale()),
                new SynchedEntityData.DataValue(13, EntityDataSerializers.QUATERNION, nmsTransf.leftRotation()),
                new SynchedEntityData.DataValue(14, EntityDataSerializers.QUATERNION, nmsTransf.rightRotation()),
                new SynchedEntityData.DataValue(23, EntityDataSerializers.ITEM_STACK, CraftItemStack.asNMSCopy(itemDisplay.getItemStack())),
                new SynchedEntityData.DataValue(24, EntityDataSerializers.BYTE, (byte) itemDisplay.getTransform().ordinal())
        ));
        Bukkit.getOnlinePlayers().forEach(player -> this.sendPacket(player, packet));
    }

    @Override
    public void destroyEntity(final int entityId) {
        final ClientboundRemoveEntitiesPacket packet = new ClientboundRemoveEntitiesPacket(entityId);
        Bukkit.getOnlinePlayers().forEach(player -> this.sendPacket(player, packet));
    }

    @Override
    public FakeMap createMap() {
        int mapId = getNewMapId();
        return this.createMap(mapId, new MapId(mapId));
    }

    @Override
    public void sendMap(final FakeMap map) {
        final ClientboundMapItemDataPacket packet = new ClientboundMapItemDataPacket(
                (MapId) getMapHandle(map),
                (byte) 0,
                true,
                Collections.emptyList(),
                new MapItemSavedData.MapPatch(0,
                        0,
                        128,
                        128,
                        this.getMapData(map))
        );
        Bukkit.getOnlinePlayers().forEach(player -> this.sendPacket(player, packet));
    }

    @Override
    public EnumSet<Feature> getImplementedFeatures() {
        return FEATURES_DISPLAY;
    }

    private void sendPacket(final Player player, final Packet<?> packet) {
        ServerGamePacketListenerImpl con = ((CraftPlayer) player).getHandle().connection;
        for (Method declaredMethod : con.getClass().getDeclaredMethods()) {
            System.out.println("DEBUG " + declaredMethod);
        }
        con.send(packet);
    }

    private int getNewEntityId() {
        if (this.nextEntityId >= this.config.entityIdRangeMax()) {
            this.nextEntityId = this.config.entityIdRangeMin();
            return this.nextEntityId;
        } else {
            return this.nextEntityId++;
        }
    }

    private int getNewMapId() {
        if (this.nextMapId >= this.config.mapIdRangeMax()) {
            this.nextMapId = this.config.mapIdRangeMin();
            return this.nextMapId;
        } else {
            return this.nextMapId++;
        }
    }

}
