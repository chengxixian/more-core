package io.github.chengxixian.dsl.proxy;

import com.mojang.authlib.GameProfile;
import io.netty.channel.ChannelFutureListener;
import net.minecraft.network.Connection;
import net.minecraft.network.ConnectionProtocol;
import net.minecraft.network.DisconnectionDetails;
import net.minecraft.network.PacketProcessor;
import net.minecraft.network.TickablePacketListener;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.*;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.network.protocol.cookie.ServerboundCookieResponsePacket;
import net.minecraft.network.protocol.game.*;
import net.minecraft.network.protocol.ping.ServerboundPingRequestPacket;
import net.minecraft.server.MinecraftServer;
import net.neoforged.neoforge.network.connection.ConnectionType;
import org.jspecify.annotations.Nullable;

/**
 * Proxy-side {@link ServerGamePacketListener} installed on each real client's {@link Connection}
 * once Configuration completes. Via {@code ConnectionMixin} on {@code genericsFtw}, every inbound
 * vanilla or modded Play packet is intercepted and routed transparently to the player's current Worker.
 */
public final class ProxyServerGameListener
        implements ServerGamePacketListener, TickablePacketListener, GameProtocols.Context {
    private final MinecraftServer server;
    private final Connection connection;
    private final GameProfile profile;
    private final ConnectionType connectionType;
    private final Router router;

    public ProxyServerGameListener(
            MinecraftServer server,
            Connection connection,
            GameProfile profile,
            ConnectionType connectionType,
            Router router
    ) {
        this.server = server;
        this.connection = connection;
        this.profile = profile;
        this.connectionType = connectionType;
        this.router = router;
    }

    @SuppressWarnings("unchecked")
    public void handleInboundGamePacket(Packet<?> packet) {
        if (packet instanceof ServerboundChatPacket chatPacket) {
            router.broadcastGlobalChat(profile.id(), profile.name(), chatPacket.message());
            return;
        }
        router.forwardToWorker(profile.id(), (Packet<? super ServerGamePacketListener>) packet);
    }

    @Override
    public PacketFlow flow() {
        return PacketFlow.SERVERBOUND;
    }

    @Override
    public ConnectionProtocol protocol() {
        return ConnectionProtocol.PLAY;
    }

    @Override
    public void onDisconnect(DisconnectionDetails details) {
        router.handleClientDisconnect(profile.id(), details);
    }

    @Override
    public boolean isAcceptingMessages() {
        return connection.isConnected();
    }

    @Override
    public void tick() {
        // Keepalive and entity ticks are handled end-to-end by the owning Worker.
    }

    @Override
    public boolean hasInfiniteMaterials() {
        return false;
    }

    @Override
    public boolean canUseCommandBlocks() {
        return false;
    }

    @Override
    public void send(Packet<?> packet) {
        connection.send(packet);
    }

    @Override
    public void send(Packet<?> packet, @Nullable ChannelFutureListener listener) {
        connection.send(packet, listener);
    }

    @Override
    public void send(CustomPacketPayload payload) {
        connection.send(new ClientboundCustomPayloadPacket(payload));
    }

    @Override
    public void disconnect(Component reason) {
        connection.send(new ClientboundDisconnectPacket(reason));
        connection.disconnect(reason);
    }

    @Override
    public Connection getConnection() {
        return connection;
    }

    @Override
    public PacketProcessor getPacketProcessor() {
        return server.packetProcessor();
    }

    @Override
    public ConnectionType getConnectionType() {
        return connectionType;
    }

    // All typed handle* methods are bypassed by ConnectionMixin -> handleInboundGamePacket,
    // but implemented cleanly to satisfy the MC 26.3 ServerGamePacketListener contract.
    @Override public void handlePunch(ServerboundPunchPacket p) {}
    @Override public void handleChat(ServerboundChatPacket p) {}
    @Override public void handleChatCommand(ServerboundChatCommandPacket p) {}
    @Override public void handleSignedChatCommand(ServerboundChatCommandSignedPacket p) {}
    @Override public void handleChatAck(ServerboundChatAckPacket p) {}
    @Override public void handleClientCommand(ServerboundClientCommandPacket p) {}
    @Override public void handleContainerButtonClick(ServerboundContainerButtonClickPacket p) {}
    @Override public void handleContainerClick(ServerboundContainerClickPacket p) {}
    @Override public void handlePlaceRecipe(ServerboundPlaceRecipePacket p) {}
    @Override public void handleContainerClose(ServerboundContainerClosePacket p) {}
    @Override public void handleAttack(ServerboundAttackPacket p) {}
    @Override public void handleInteract(ServerboundInteractPacket p) {}
    @Override public void handleSpectatorAction(ServerboundSpectatorActionPacket p) {}
    @Override public void handleMovePlayer(ServerboundMovePlayerPacket p) {}
    @Override public void handlePlayerAbilities(ServerboundPlayerAbilitiesPacket p) {}
    @Override public void handlePlayerAction(ServerboundPlayerActionPacket p) {}
    @Override public void handlePlayerCommand(ServerboundPlayerCommandPacket p) {}
    @Override public void handlePlayerInput(ServerboundPlayerInputPacket p) {}
    @Override public void handleSetCarriedItem(ServerboundSetCarriedItemPacket p) {}
    @Override public void handleSetCreativeModeSlot(ServerboundSetCreativeModeSlotPacket p) {}
    @Override public void handleSignUpdate(ServerboundSignUpdatePacket p) {}
    @Override public void handleUseItemOn(ServerboundUseItemOnPacket p) {}
    @Override public void handleUseItem(ServerboundUseItemPacket p) {}
    @Override public void handleTeleportToEntityPacket(ServerboundTeleportToEntityPacket p) {}
    @Override public void handlePaddleBoat(ServerboundPaddleBoatPacket p) {}
    @Override public void handleMoveVehicle(ServerboundMoveVehiclePacket p) {}
    @Override public void handleAcceptTeleportPacket(ServerboundAcceptTeleportationPacket p) {}
    @Override public void handleAcceptPlayerLoad(ServerboundPlayerLoadedPacket p) {}
    @Override public void handleRecipeBookSeenRecipePacket(ServerboundRecipeBookSeenRecipePacket p) {}
    @Override public void handleBundleItemSelectedPacket(ServerboundSelectBundleItemPacket p) {}
    @Override public void handleRecipeBookChangeSettingsPacket(ServerboundRecipeBookChangeSettingsPacket p) {}
    @Override public void handleSeenAdvancements(ServerboundSeenAdvancementsPacket p) {}
    @Override public void handleCustomCommandSuggestions(ServerboundCommandSuggestionPacket p) {}
    @Override public void handleSetCommandBlock(ServerboundSetCommandBlockPacket p) {}
    @Override public void handleSetCommandMinecart(ServerboundSetCommandMinecartPacket p) {}
    @Override public void handlePickItemFromBlock(ServerboundPickItemFromBlockPacket p) {}
    @Override public void handlePickItemFromEntity(ServerboundPickItemFromEntityPacket p) {}
    @Override public void handleRenameItem(ServerboundRenameItemPacket p) {}
    @Override public void handleSetBeaconPacket(ServerboundSetBeaconPacket p) {}
    @Override public void handleSetGameRule(ServerboundSetGameRulePacket p) {}
    @Override public void handleSetStructureBlock(ServerboundSetStructureBlockPacket p) {}
    @Override public void handleSetTestBlock(ServerboundSetTestBlockPacket p) {}
    @Override public void handleTestInstanceBlockAction(ServerboundTestInstanceBlockActionPacket p) {}
    @Override public void handleSelectTrade(ServerboundSelectTradePacket p) {}
    @Override public void handleEditBook(ServerboundEditBookPacket p) {}
    @Override public void handleEntityTagQuery(ServerboundEntityTagQueryPacket p) {}
    @Override public void handleContainerSlotStateChanged(ServerboundContainerSlotStateChangedPacket p) {}
    @Override public void handleBlockEntityTagQuery(ServerboundBlockEntityTagQueryPacket p) {}
    @Override public void handleSetJigsawBlock(ServerboundSetJigsawBlockPacket p) {}
    @Override public void handleJigsawGenerate(ServerboundJigsawGeneratePacket p) {}
    @Override public void handleChangeDifficulty(ServerboundChangeDifficultyPacket p) {}
    @Override public void handleChangeGameMode(ServerboundChangeGameModePacket p) {}
    @Override public void handleLockDifficulty(ServerboundLockDifficultyPacket p) {}
    @Override public void handleChatSessionUpdate(ServerboundChatSessionUpdatePacket p) {}
    @Override public void handleConfigurationAcknowledged(ServerboundConfigurationAcknowledgedPacket p) {}
    @Override public void handleChunkBatchReceived(ServerboundChunkBatchReceivedPacket p) {}
    @Override public void handleDebugSubscriptionRequest(ServerboundDebugSubscriptionRequestPacket p) {}
    @Override public void handleClientTickEnd(ServerboundClientTickEndPacket p) {}
    @Override public void handleKeepAlive(ServerboundKeepAlivePacket p) {}
    @Override public void handlePong(ServerboundPongPacket p) {}
    @Override public void handleCustomPayload(ServerboundCustomPayloadPacket p) {}
    @Override public void handleResourcePackResponse(ServerboundResourcePackPacket p) {}
    @Override public void handleClientInformation(ServerboundClientInformationPacket p) {}
    @Override public void handleCustomClickAction(ServerboundCustomClickActionPacket p) {}
    @Override public void handleCookieResponse(ServerboundCookieResponsePacket p) {}
    @Override public void handlePingRequest(ServerboundPingRequestPacket p) {}
}
