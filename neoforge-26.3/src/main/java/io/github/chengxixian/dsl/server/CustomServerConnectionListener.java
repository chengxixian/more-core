package io.github.chengxixian.dsl.server;

import com.mojang.logging.LogUtils;
import io.github.chengxixian.dsl.core.config.DslConfig;
import io.github.chengxixian.dsl.mixin.ServerConnectionListenerAccessor;
import io.github.chengxixian.dsl.protocol.DslProtocol;
import io.github.chengxixian.dsl.worker.WorkerListenerImpl;
import io.netty.bootstrap.ServerBootstrap;
import io.netty.channel.Channel;
import io.netty.channel.ChannelException;
import io.netty.channel.ChannelInitializer;
import io.netty.channel.ChannelOption;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.EventLoopGroupHolder;
import net.minecraft.server.network.ServerConnectionListener;
import net.neoforged.neoforge.network.DualStackUtils;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.util.function.Supplier;

/**
 * Custom {@link ServerConnectionListener} switching network frontend initialization
 * by node role for MC 26.3 (Thesis Chapter 5):
 * <ul>
 *     <li>Proxy: standard vanilla Handshake -&gt; Login -&gt; Configuration -&gt; Play pipeline</li>
 *     <li>Worker: 5-stage internal DSL tunnel directly bound to {@link WorkerListenerImpl}</li>
 * </ul>
 */
public final class CustomServerConnectionListener extends ServerConnectionListener {
    private static final Logger LOGGER = LogUtils.getLogger();

    private final Supplier<WorkerListenerImpl> workerListenerSupplier;

    public CustomServerConnectionListener(
            MinecraftServer server,
            Supplier<WorkerListenerImpl> workerListenerSupplier
    ) {
        super(server);
        this.workerListenerSupplier = workerListenerSupplier;
    }

    @Override
    public void startTcpServerListener(@Nullable InetAddress address, int port) throws IOException {
        if (DslConfig.get().isProxy()) {
            super.startTcpServerListener(address, port);
            return;
        }

        if (address == null) {
            address = new InetSocketAddress(port).getAddress();
        }
        DualStackUtils.checkIPv6(address);

        var channels = ((ServerConnectionListenerAccessor) (Object) this).dsl$getChannels();
        synchronized (channels) {
            EventLoopGroupHolder eventLoopGroupHolder = EventLoopGroupHolder.remote(getServer().useNativeTransport());
            LOGGER.info("Worker {} using {} tunnel listener",
                    DslConfig.get().workerId(),
                    getServer().useNativeTransport() ? "native" : "NIO");

            channels.add(new ServerBootstrap()
                    .channel(eventLoopGroupHolder.serverChannelCls())
                    .childHandler(new ChannelInitializer<Channel>() {
                        @Override
                        protected void initChannel(Channel channel) {
                            try {
                                channel.config().setOption(ChannelOption.TCP_NODELAY, true);
                                channel.config().setOption(ChannelOption.SO_KEEPALIVE, true);
                            } catch (ChannelException ignored) {
                            }
                            DslProtocol.configureTunnelPipeline(channel.pipeline(), DslProtocol.Direction.SERVERBOUND);
                            WorkerListenerImpl listener = workerListenerSupplier.get();
                            if (listener == null) {
                                LOGGER.warn("Rejecting early tunnel connection before WorkerListenerImpl ready");
                                channel.close();
                                return;
                            }
                            channel.pipeline().addLast("worker_listener", listener);
                        }
                    })
                    .group(eventLoopGroupHolder.serverEventLoopGroup())
                    .localAddress(address, port)
                    .bind()
                    .syncUninterruptibly());
        }
    }
}
