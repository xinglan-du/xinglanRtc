package cn.duxinglan.media.impl.signaling.webrtc;

import cn.duxinglan.media.core.signaling.ISignalingChannelEvent;
import cn.duxinglan.media.impl.signaling.webrtc.handler.WebrtcNodeHandle;
import io.netty.bootstrap.ServerBootstrap;
import io.netty.channel.Channel;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelInitializer;
import io.netty.channel.MultiThreadIoEventLoopGroup;
import io.netty.channel.nio.NioIoHandler;
import io.netty.channel.socket.SocketChannel;
import io.netty.channel.socket.nio.NioServerSocketChannel;
import io.netty.handler.codec.http.HttpObjectAggregator;
import io.netty.handler.codec.http.HttpServerCodec;
import io.netty.handler.codec.http.websocketx.WebSocketServerProtocolHandler;
import io.netty.handler.codec.http.websocketx.extensions.compression.WebSocketServerCompressionHandler;
import io.netty.handler.logging.LogLevel;
import io.netty.handler.logging.LoggingHandler;
import io.netty.handler.stream.ChunkedWriteHandler;
import lombok.Getter;
import lombok.extern.slf4j.Slf4j;

/**
 *
 * 版权所有 (c) 2025 www.duxinglan.cn
 * <p>
 * 项目名称：xinglanRtc
 * <p>
 * 本文件属于 xinglanRtc 项目的一部分。
 * <p>
 * 本软件依据 XinglanRtc 非商业许可证（XNCL）授权，仅限个人非商业使用。
 * 禁止任何形式的商业用途，包括但不限于：收费安装、收费部署、
 * 收费运维、收费技术支持等行为。
 * <p>
 * 详情请参阅项目根目录下的 LICENSE 文件。
 **/
/** 管理 WebSocket 信令监听通道及其 I/O 执行器生命周期。 */
@Slf4j
public class WebsocketSignalingBootstrap {

    private final MultiThreadIoEventLoopGroup bossGroup;  // 接收连接
    private final MultiThreadIoEventLoopGroup workerGroup;
    private final ServerBootstrap serverBootstrap;

    private final int port;
    private final String path;

    @Getter
    private Channel channel;


    public WebsocketSignalingBootstrap(int port, String path, ISignalingChannelEvent<ChannelHandlerContext> signalingTransportEvent) {
        this.port = port;
        this.path = path;

        this.bossGroup = new MultiThreadIoEventLoopGroup(
                1,
                NioIoHandler.newFactory()
        );

        this.workerGroup = new MultiThreadIoEventLoopGroup(
                NioIoHandler.newFactory()
        );
        this.serverBootstrap = new ServerBootstrap();
        this.serverBootstrap.group(bossGroup, workerGroup)
                .channel(NioServerSocketChannel.class)
                .handler(new LoggingHandler(LogLevel.INFO))
                .childHandler(new ChannelInitializer<SocketChannel>() {
                    @Override
                    protected void initChannel(SocketChannel ch) throws Exception {
                        ch.pipeline()
                                .addLast(new HttpServerCodec())
                                .addLast(new HttpObjectAggregator(65536))
                                .addLast(new ChunkedWriteHandler())
                                .addLast(new WebSocketServerCompressionHandler(0))
                                .addLast(new WebSocketServerProtocolHandler(path, null, true))
                                .addLast(new WebrtcNodeHandle(signalingTransportEvent));
                    }
                });
    }


    public void start() {
        try {
            channel = this.serverBootstrap.bind(port).sync().channel();
        } catch (InterruptedException e) {
            log.error(e.getMessage(), e);
        }
    }


    /** 停止接纳新信令连接，不等待媒体清理。 */
    public void stopAccepting() {
        if (channel != null) channel.close();
    }

    /** 关闭信令执行器，服务应先关闭全部会话。 */
    public void stop() {
        stopAccepting();
        bossGroup.shutdownGracefully();
        workerGroup.shutdownGracefully();
    }

}
