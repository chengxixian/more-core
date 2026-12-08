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
import io.netty.channel.EventLoopGroup;
import io.netty.channel.epoll.Epoll;
import io.netty.channel.epoll.EpollEventLoopGroup;
import io.netty.channel.epoll.EpollServerSocketChannel;
import io.netty.channel.nio.NioEventLoopGroup;
import io.netty.channel.socket.ServerSocketChannel;
import io.netty.channel.socket.nio.NioServerSocketChannel;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerConnectionListener;
import net.neoforged.neoforge.network.DualStackUtils;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.util.function.Supplier;

/**
 * Custom {@link ServerConnectionListener} switching network frontend initialization
 * by node role (Thesis Chapter 5):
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
            // ProxyFrontendInit: full vanilla handshake/login/configuration pipeline for unmodified clients.
            super.startTcpServerListener(address, port);
            return;
        }

        // WorkerFrontendInit: direct internal tunnel accepting Proxy -> Worker multiplexed packets.
        if (address == null) {
            address = new InetSocketAddress(port).getAddress();
        }
        DualStackUtils.checkIPv6(address);

        var channels = ((ServerConnectionListenerAccessor) (Object) this).dsl$getChannels();
        synchronized (channels) {
            Class<? extends ServerSocketChannel> channelClass;
            EventLoopGroup eventLoopGroup;
            if (Epoll.isAvailable() && getServer().isEpollEnabled()) {
                channelClass = EpollServerSocketChannel.class;
                eventLoopGroup = SERVER_EPOLL_EVENT_GROUP.get();
                LOGGER.info("Worker {} using epoll tunnel listener", DslConfig.get().workerId());
            } else {
                channelClass = NioServerSocketChannel.class;
                eventLoopGroup = SERVER_EVENT_GROUP.get();
                LOGGER.info("Worker {} using NIO tunnel listener", DslConfig.get().workerId());
            }

            channels.add(new ServerBootstrap()
                    .channel(channelClass)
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
                    .group(eventLoopGroup)
                    .localAddress(address, port)
                    .bind()
                    .syncUninterruptibly());
        }
    }
}
