 /*
  * 版权所有 (c) 2025 www.duxinglan.cn
  *
  * 项目名称：xinglanRtc
  *
  * 本文件属于 xinglanRtc 项目的一部分。
  *
  * 本软件依据 XinglanRtc 非商业许可证（XNCL）授权，仅限个人非商业使用。
  * 禁止任何形式的商业用途，包括但不限于：收费安装、收费部署、
  * 收费运维、收费技术支持等行为。
  *
  * 详情请参阅项目根目录下的 LICENSE 文件。
  */
package cn.duxinglan.media.service;

import cn.duxinglan.ice.message.StunMessage;
import cn.duxinglan.media.config.WebrtcConfig;
import cn.duxinglan.media.core.context.ChannelContext;
import cn.duxinglan.media.core.endpoint.EndpointFactory;
import cn.duxinglan.media.core.MediaSession;
import cn.duxinglan.media.core.signaling.ISignalingChannelEvent;
import cn.duxinglan.media.core.signaling.ProtocolType;
import cn.duxinglan.media.core.signaling.SignalMessage;
import cn.duxinglan.media.core.signaling.SignalServer;
import cn.duxinglan.media.impl.TransportContext;
import cn.duxinglan.media.impl.WebrtcTransportSession;
import cn.duxinglan.media.impl.ice.IceProcessor;
import cn.duxinglan.media.impl.signaling.WsSignalingConnection;
import cn.duxinglan.media.impl.signaling.webrtc.WebsocketSignalingBootstrap;
import cn.duxinglan.media.impl.webrtc.endpoint.WebRtcEndpoint;
import cn.duxinglan.media.transport.udp.*;
import cn.duxinglan.room.RoomService;
import io.netty.buffer.ByteBuf;
import io.netty.channel.Channel;
import io.netty.channel.ChannelHandlerContext;
import io.netty.util.concurrent.DefaultEventExecutorGroup;
import io.netty.util.concurrent.DefaultThreadFactory;
import io.netty.util.concurrent.EventExecutor;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.NonNull;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.util.ArrayList;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;


/**
 * 管理远端关联、入站分流、信令、STUN 和媒体执行器及 UDP 生命周期。
 * <p>
 * 关闭需要先调用接受的端口，保证不再传输数据到本类中；此类不做数据处理，只做关联和分流。
 */
@Slf4j
public class WebrtcService implements ISignalingChannelEvent<ChannelHandlerContext>, WebRtcEndpoint.WebrtcProcessorEvent, IceProcessor.IceProcessorEvent, ChannelListener {

    private final WebsocketSignalingBootstrap websocketSignalingBootstrap;

    private final cn.duxinglan.media.core.Channel udpChannel;

    private final SignalServer signalServer = SignalServer.getInstance();

    /**
     * wsSignalingConnectionMap 是一个线程安全的集合，用于存储 WebSocket 信令连接的映射关系。
     * 其中键为 Netty 的 ChannelHandlerContext，用于标识具体的客户端连接，
     * 值为 WsSignalingConnection 类的实例，用于处理信道的信令消息传输。
     * <p>
     * 该变量的主要用途是在 WebRTC 信令服务中，管理客户端与服务端的信令连接关系，
     * 以支持信令的收发以及连接的生命周期管理。
     */
    private final Map<ChannelHandlerContext, WsSignalingConnection> wsSignalingConnectionMap = new ConcurrentHashMap<>();

    /**
     * 本服务创建的端点，供关闭时回收。
     */
    private final Map<String, WebRtcEndpoint> endpoints = new ConcurrentHashMap<>();


    /** 已提名的 UDP 上下文对应的传输。收包和控制报文编码线程只读此索引。 */
    private final Map<UdpChannelContext, WebrtcTransportSession> webrtcNodeServerMap = new ConcurrentHashMap<>();


    /**
     * 已提名远端地址对应的 UDP 上下文。媒体收包线程只查询此索引。
     */
    private final Map<InetSocketAddress, UdpChannelContext> channelContextMap = new ConcurrentHashMap<>();

    /** 串行化 ICE 登记、传输发布和索引清理，收包查询不获取此锁。 */
    private final Object transportLock = new Object();

    /** 服务停止后拒绝新的 ICE 登记和传输绑定，由 transportLock 保护。 */
    private boolean stopping;

    private final IceProcessor iceProcessor = new IceProcessor(this);

    private final Map<String, TransportContext> iceContextMap = new ConcurrentHashMap<>();

    /**
     * 服务内所有 WebRTC 会话共享的媒体执行器组。
     */
    private final DefaultEventExecutorGroup executorGroup;

    /**
     * 单线程串行处理 STUN，队列满或关闭时显式拒绝，禁止在 UDP 收包线程执行。
     */
    private final EventExecutor stunExecutor;

    /**
     * 创建服务及共享执行器。
     *
     * @param config 服务配置
     * @throws IllegalArgumentException 媒体线程数非正数时抛出
     */
    public WebrtcService(WebrtcConfig config) {
        if (config.getMediaThreadCount() <= 0) {
            log.error("媒体线程数必须为正整数，实际:{}", config.getMediaThreadCount());
            throw new IllegalArgumentException("mediaThreadCount must be positive");
        }
        websocketSignalingBootstrap = new WebsocketSignalingBootstrap(config.getSignalingPort(), config.getSignalingPath(), this);
        this.udpChannel = new UdpChannel(config.getWebrtcRtpPort(), config.getMaxEncodedQueueSize(), this);

        // 服务统一分配固定线程，每个会话只在创建时选择一次
        int mediaThreadCount = config.getMediaThreadCount();
        //创建线程池
        this.executorGroup = new DefaultEventExecutorGroup(mediaThreadCount, new DefaultThreadFactory("webrtc-media"));
        stunExecutor = executorGroup.next();
        //注册webrtc的端点处理
        EndpointFactory.getInstance().registerEndpointCreator(ProtocolType.WEBRTC, () -> {
            try {
                RoomService instance = RoomService.getInstance();
                WebRtcEndpoint webRtcEndpoint = new WebRtcEndpoint(WebrtcService.this, executorGroup.next());
                endpoints.put(webRtcEndpoint.getMediaSession().getSessionId(), webRtcEndpoint);
                instance.addEndpoint(webRtcEndpoint);
                return webRtcEndpoint;
            } catch (Exception e) {
                log.error(e.getMessage(), e);
                return null;
            }
        });


    }


    /**
     * 启动 UDP、专用发送线程和信令服务，并注册正常 JVM 退出时的清理入口。
     *
     * @throws IOException UDP 初始化失败时抛出
     */
    public void start() throws IOException {
        this.udpChannel.start();
        this.websocketSignalingBootstrap.start();
        Runtime.getRuntime().addShutdownHook(new Thread(this::stop, "webrtc-shutdown"));
    }

    /**
     * 登记新信令连接，停止期间拒绝迟到连接。
     *
     * @param context 信令通道
     */
    @Override
    public void onAction(ChannelHandlerContext context) {
        wsSignalingConnectionMap.put(context, new WsSignalingConnection(context));
    }

    @Override
    public void handleSignalingData(ChannelHandlerContext context, SignalMessage signalMessage) {
        WsSignalingConnection wsSignalingConnection = wsSignalingConnectionMap.get(context);
        if (wsSignalingConnection != null) {
            signalServer.onMessage(wsSignalingConnection, signalMessage);
        }
    }


    /**
     * 信令断开时移除端点及所属会话。
     *
     * @param context 信令通道
     */
    @Override
    public void onClosed(ChannelHandlerContext context) {
        WsSignalingConnection remove = wsSignalingConnectionMap.remove(context);
        if (remove != null) signalServer.onClose(remove);
    /*    WebrtcNodeServer remove = webrtcNodeServerMap.remove(context);
        if (remove != null) {
            remove.close();
        }*/
    }

    public Channel[] getChannels() {
        return new Channel[]{websocketSignalingBootstrap.getChannel()};
    }

    /**
     * 发布已协商 ICE 信息，关闭后拒绝重新注册。
     *
     * @param context 会话传输上下文
     */
    @Override
    public void onIceInfo(TransportContext context) {
        synchronized (transportLock) {
            // 与端点关闭串行更新，防止排队中的协商任务重新登记已关闭会话。
            if (stopping || context.getSession().isClosed()) {
                return;
            }
            iceContextMap.put(context.getLocal().ufrag(), context);
            iceContextMap.put(context.getRemote().ufrag(), context);
        }
    }

    @Override
    public Optional<TransportContext> findByUfrag(String ufrag) {
        //在这里获取ice的上下文
        TransportContext transportContext = iceContextMap.get(ufrag);
        return Optional.ofNullable(transportContext);
    }

    /**
     * 为已认证并提名的地址建立传输，成功提交媒体发送器绑定后向收包线程发布索引。
     *
     * @param remoteAddress 远端 UDP 地址和端口
     * @param transportContext ICE 认证关联的传输上下文
     * @return 是否已有或成功建立传输绑定
     */
    @Override
    public boolean onTransportContext(InetSocketAddress remoteAddress, TransportContext transportContext) {
        synchronized (transportLock) {
            MediaSession session = transportContext.getSession();
            if (stopping || session.isClosed()) {
                return false;
            }

            UdpChannelContext previousContext = channelContextMap.get(remoteAddress);
            WebrtcTransportSession previousSession = previousContext == null ? null : webrtcNodeServerMap.get(previousContext);
            // STUN 重传可能重复提名。只有远端归属变化时才换一个上下文身份。
            if (previousSession != null && previousSession.getSessionId().equals(session.getSessionId())) {
                return true;
            }

            UdpChannelContext channelContext = new UdpChannelContext(udpChannel, remoteAddress, this::encodeControlPacket);
            WebrtcTransportSession transportSession = new WebrtcTransportSession(channelContext, transportContext);
            // 先提交绑定再发布索引，保证收包线程投递的媒体任务排在绑定之后
            if (!session.bindMediaPacketSender(transportSession)) {
                log.warn("绑定媒体发送器被拒绝，远端地址:{}", remoteAddress);
                transportSession.close();
                channelContext.close();
                return false;
            }
            if (previousSession != null) {
                removeTransport(previousContext, previousSession);
            }
            webrtcNodeServerMap.put(channelContext, transportSession);
            channelContextMap.put(remoteAddress, channelContext);
            return true;
        }
    }

    /**
     * 按源地址回复 STUN。普通连通性检查无需持久化 UDP 上下文。
     * @param remoteAddress 远端 UDP 地址和端口
     * @param stunMessage 待编码的回复
     */
    @Override
    public void onSendStunMessage(InetSocketAddress remoteAddress, StunMessage stunMessage) {
        ByteBuf byteBuf = udpChannel.allocateByteBuf(stunMessage.getTotalLength());
        boolean submitted = false;
        try {
            // 只有发送队列接纳数据报后才移交缓冲区引用。
            stunMessage.writeTo(byteBuf);
            udpChannel.send(remoteAddress, byteBuf);
            submitted = true;
        } catch (IOException e) {
            log.debug("提交 STUN 回复失败，远端地址:{}", remoteAddress, e);
        } finally {
            if (!submitted) {
                byteBuf.release();
            }
        }
    }

    /**
     * 移除已关闭会话的全部 ICE 和远端传输索引。
     *
     * @param sessionId 已关闭会话
     */
    @Override
    public void onEndpointClosed(String sessionId) {
        synchronized (transportLock) {
            // 移除 ICE 登记和已发布传输，防止迟到的 STUN 重新登记已关闭会话。
            endpoints.remove(sessionId);
            iceContextMap.values().removeIf(context -> context.getSession().getSessionId().equals(sessionId));
            webrtcNodeServerMap.forEach((context, transport) -> {
                if (transport.getSessionId().equals(sessionId)) {
                    removeTransport(context, transport);
                }
            });
        }
    }

    /**
     * 将 STUN 数据投递到独立线程，借用原始引用且不改变原始索引。
     * 保留的独立引用在任务结束、服务关闭跳过处理或提交失败时释放。
     *
     * @param remoteAddress STUN 请求的 UDP 来源地址
     * @param packet         调用期间有效的原始 STUN 数据
     */
    private void submitStunPacket(InetSocketAddress remoteAddress, @NonNull ByteBuf packet) {
        // 在入队前保留引用，保证排队期间缓冲区仍然有效
        packet.retain();
        boolean submitted = false;
        try {
            stunExecutor.execute(() -> {
                try {
                    iceProcessor.receiveProcess(remoteAddress, packet);
                } catch (Exception e) {
                    log.warn("STUN处理失败，远端地址:{}", remoteAddress, e);
                } finally {
                    // 释放属于异步任务的引用
                    packet.release();
                }
            });
            submitted = true;
        } catch (RejectedExecutionException e) {
            log.warn("STUN队列已满或执行器已关闭，丢弃数据，远端地址:{}", remoteAddress);
        } finally {
            // 提交失败时没有任务接管引用，由当前线程回收
            if (!submitted) {
                packet.release();
            }
        }
    }

    /**
     * 停止服务并等待已接纳任务清理，只允许从外部控制线程调用，禁止工作线程阻塞等待自身。
     */
    public void stop() {
        synchronized (transportLock) {
            // 先禁止迟到的 ICE 任务发布新绑定，再停止网络接收。
            stopping = true;
        }
        //先停止接受端点创建
        EndpointFactory.getInstance().unregisterEndpointCreator(ProtocolType.WEBRTC);
        try {
            udpChannel.stop();
        } catch (IOException e) {
            log.error("停止UDP通道失败", e);
        }
        synchronized (transportLock) {
            webrtcNodeServerMap.forEach(this::removeTransport);
            iceContextMap.clear();
        }

        websocketSignalingBootstrap.stopAccepting();


        for (ChannelHandlerContext context : new ArrayList<>(wsSignalingConnectionMap.keySet())) {
            onClosed(context);
            context.close();
        }
        for (WebRtcEndpoint endpoint : endpoints.values()) {
            endpoint.close();
            endpoint.getMediaSession().release();
        }

        // 已接纳的包清理完成后再终止共享媒体执行器，不能 shutdownNow 丢弃资源任务
        if (!executorGroup.shutdownGracefully(0, 10, TimeUnit.SECONDS).awaitUninterruptibly(15000)) {
            log.warn("媒体执行器未在期限内关闭");
        }

        websocketSignalingBootstrap.stop();
    }

    /**
     * 在持有传输锁时解除指定传输，保留可能已发布的同地址新上下文。
     * @param context 待移除的 UDP 上下文
     * @param transport 该上下文对应的传输
     */
    private void removeTransport(UdpChannelContext context, WebrtcTransportSession transport) {
        // 先解除查找入口，再关闭旧传输及关联的握手资源。
        channelContextMap.remove(context.getRemoteAddress(), context);
        webrtcNodeServerMap.remove(context, transport);
        transport.close();
        context.close();
    }

    /**
     * 接管 UDP 原始引用，在接收线程记录到达时间并直接分流到 STUN 或所属 Session。
     * 不修改原始索引，所有路径释放原始引用；异步入口自行保留额外引用。
     *
     * @param socketAddress 远端地址
     * @param packet        接管的一次缓冲区引用
     */
    @Override
    public void onReceive(InetSocketAddress socketAddress, ByteBuf packet) {
        try {
            long arrivalTimeNs = System.nanoTime();
            // STUN 探测只传来源地址。媒体包只允许进入已有 ICE 绑定的传输。
            if (iceProcessor.isStunMessage(packet)) {
                submitStunPacket(socketAddress, packet);
                return;
            }
            UdpChannelContext context = channelContextMap.get(socketAddress);
            if (context == null) {
                return;
            }
            WebrtcTransportSession session = webrtcNodeServerMap.get(context);
            if (session != null) {
                session.submitInboundPacket(new InboundPacket(context, arrivalTimeNs, packet));
            }
        } finally {
            packet.release();
        }

    }

    /**
     * 在 STUN 或 DTLS 调用线程同步编码控制数据，保持原有 send(BasePacket) 调用契约。
     *
     * @param outboundPacket 借用的控制报文
     * @return 独立编码引用，调用方负责释放或移交；传输失效时返回 null
     */
    private ByteBuf encodeControlPacket(OutboundPacket outboundPacket) {
        ChannelContext context = outboundPacket.channelContext();
        WebrtcTransportSession session = webrtcNodeServerMap.get(context);
        if (session == null) {
            log.debug("传输已移除，丢弃控制报文，远端地址:{}", context.getRemoteAddress());
            return null;
        }
        return session.sendProcess(outboundPacket);
    }
}
