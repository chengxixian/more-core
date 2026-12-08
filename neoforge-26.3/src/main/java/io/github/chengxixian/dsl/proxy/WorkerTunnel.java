package io.github.chengxixian.dsl.proxy;

import com.mojang.logging.LogUtils;
import io.github.chengxixian.dsl.core.config.DslConfig.WorkerEndpoint;
import io.github.chengxixian.dsl.protocol.DslPacket;
import io.github.chengxixian.dsl.protocol.DslProtocol;
import io.github.chengxixian.dsl.protocol.ServerboundInternalListener;
import io.netty.bootstrap.Bootstrap;
import io.netty.channel.Channel;
import io.netty.channel.ChannelFuture;
import io.netty.channel.ChannelInitializer;
import io.netty.channel.ChannelOption;
import io.netty.channel.nio.NioEventLoopGroup;
import io.netty.channel.socket.SocketChannel;
import io.netty.channel.socket.nio.NioSocketChannel;
import org.slf4j.Logger;

/**
 * Single persistent TCP Netty client tunnel between the Proxy and one Worker node
 * (Thesis Section 4.4.2).
 */
public final class WorkerTunnel {
    private static final Logger LOGGER = LogUtils.getLogger();

    private final WorkerEndpoint endpoint;
    private final Router router;
    private volatile Channel channel;
    private volatile boolean closed;

    public WorkerTunnel(WorkerEndpoint endpoint, Router router) {
        this.endpoint = endpoint;
        this.router = router;
    }

    public int workerId() {
        return endpoint.workerId();
    }

    public WorkerEndpoint endpoint() {
        return endpoint;
    }

    public boolean isOpen() {
        Channel ch = this.channel;
        return ch != null && ch.isActive();
    }

    public void connectBlocking(NioEventLoopGroup group, long maxWaitMs) {
        long deadline = System.currentTimeMillis() + maxWaitMs;
        Bootstrap bootstrap = new Bootstrap()
                .group(group)
                .channel(NioSocketChannel.class)
                .option(ChannelOption.TCP_NODELAY, true)
                .option(ChannelOption.SO_KEEPALIVE, true)
                .handler(new ChannelInitializer<SocketChannel>() {
                    @Override
                    protected void initChannel(SocketChannel ch) {
                        DslProtocol.configureTunnelPipeline(ch.pipeline(), DslProtocol.Direction.PROXYBOUND);
                        ch.pipeline().addLast("proxy_listener", new ProxyListenerImpl(endpoint.workerId(), router));
                    }
                });

        while (!closed) {
            try {
                ChannelFuture future = bootstrap.connect(endpoint.host(), endpoint.port()).sync();
                this.channel = future.channel();
                LOGGER.info("Connected tunnel to Worker {} at {}:{}",
                        endpoint.workerId(), endpoint.host(), endpoint.port());
                return;
            } catch (Exception e) {
                if (System.currentTimeMillis() >= deadline) {
                    throw new IllegalStateException(
                            "Timed out connecting tunnel to Worker " + endpoint.workerId()
                                    + " at " + endpoint.host() + ":" + endpoint.port(), e);
                }
                try {
                    Thread.sleep(250L);
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException("Interrupted while connecting to Worker " + endpoint.workerId(), ie);
                }
            }
        }
    }

    public void send(DslPacket<ServerboundInternalListener> packet) {
        Channel ch = this.channel;
        if (ch != null && ch.isActive()) {
            ch.writeAndFlush(packet);
        } else {
            LOGGER.warn("Dropped packet {} for Worker {} because tunnel is inactive",
                    packet.getClass().getSimpleName(), endpoint.workerId());
        }
    }

    public void close() {
        closed = true;
        Channel ch = this.channel;
        if (ch != null) {
            ch.close();
        }
    }
}
