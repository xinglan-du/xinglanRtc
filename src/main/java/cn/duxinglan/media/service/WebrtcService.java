/*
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
 */
package cn.duxinglan.media.service;

import cn.duxinglan.ice.message.StunMessage;
import cn.duxinglan.media.config.WebrtcConfig;
import cn.duxinglan.media.core.context.ChannelContext;
import cn.duxinglan.media.core.endpoint.EndpointFactory;
import cn.duxinglan.media.core.signaling.ISignalingChannelEvent;
import cn.duxinglan.media.core.signaling.ProtocolType;
import cn.duxinglan.media.core.signaling.SignalMessage;
import cn.duxinglan.media.core.signaling.SignalServer;
import cn.duxinglan.media.impl.TransportContext;
import cn.duxinglan.media.impl.WebrtcTransportSession;
import cn.duxinglan.media.impl.ice.IceProcessor;
import cn.duxinglan.media.impl.signaling.WsSignalingConnection;
import cn.duxinglan.media.impl.signaling.webrtc.WebsocketSignalingBootstrap;
import cn.duxinglan.media.impl.webrtc.WebrtcSession;
import cn.duxinglan.media.impl.webrtc.endpoint.WebRtcEndpoint;
import cn.duxinglan.media.transport.udp.*;
import cn.duxinglan.room.RoomService;
import io.netty.buffer.ByteBuf;
import io.netty.channel.Channel;
import io.netty.channel.ChannelHandlerContext;
import io.netty.util.concurrent.DefaultEventExecutorGroup;
import io.netty.util.concurrent.DefaultThreadFactory;
import lombok.extern.slf4j.Slf4j;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.util.ArrayList;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;


/** 管理远端关联、入站分流、信令、STUN 和媒体执行器及 UDP 生命周期。 */
@Slf4j
public class WebrtcService implements ISignalingChannelEvent<ChannelHandlerContext>, WebRtcEndpoint.WebrtcProcessorEvent, IceProcessor.IceProcessorEvent, ChannelListener {

    private final WebsocketSignalingBootstrap websocketSignalingBootstrap;

    private final UdpChannel udpChannel;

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


    /** 阻塞 DTLS 握手任务执行器，与媒体状态执行隔离。 */
    private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();
    /** STUN 待处理任务上限，单位为包，不包含正在执行的一个任务。 */
    private static final int MAX_PENDING_STUN_PACKETS = 1024;
    /** 单线程串行处理 STUN，队列满或关闭时显式拒绝，禁止在 UDP 收包线程执行。 */
    private final ExecutorService stunExecutor = new ThreadPoolExecutor(
            1, 1, 0L, TimeUnit.MILLISECONDS,
            new ArrayBlockingQueue<>(MAX_PENDING_STUN_PACKETS),
            new DefaultThreadFactory("webrtc-stun"), new ThreadPoolExecutor.AbortPolicy());
    /** 服务停止门闩，阻止关闭期间创建新端点和传输。 */
    private final AtomicBoolean stopped = new AtomicBoolean();
    /** 本服务创建的端点，供关闭时回收。 */
    private final Map<String, WebRtcEndpoint> endpoints = new ConcurrentHashMap<>();
    /** 保护端点、传输索引创建与关闭的短事务。 */
    private final Object lifecycleLock = new Object();

    private final Map<ChannelContext, WebrtcTransportSession> webrtcNodeServerMap = new ConcurrentHashMap<>();


    private final Map<String, TransportContext> iceContextMap = new ConcurrentHashMap<>();

    /** 保护入站分流与停止接纳，避免停止后重新创建远端上下文。 */
    private final Object inboundLock = new Object();
    /** 地址对应的稳定远端身份，生命周期清理与接收线程可并发访问。 */
    private final Map<InetSocketAddress, UdpChannelContext> channelContextMap = new ConcurrentHashMap<>();


    private final IceProcessor iceProcessor = new IceProcessor(this);

    /**
     * 服务内所有 WebRTC 会话共享的媒体执行器组。
     */
    private final DefaultEventExecutorGroup mediaExecutorGroup;


    /**
     * 创建服务及共享执行器。
     * @param config 服务配置
     * @throws IllegalArgumentException 媒体线程数非正数时抛出
     */
    public WebrtcService(WebrtcConfig config) {
        if (config.getMediaThreadCount() <= 0) {
            log.error("媒体线程数必须为正整数，实际:{}", config.getMediaThreadCount());
            throw new IllegalArgumentException("mediaThreadCount must be positive");
        }
        websocketSignalingBootstrap = new WebsocketSignalingBootstrap(config.getSignalingPort(), config.getSignalingPath(), this);
        this.udpChannel = new UdpChannel(config.getWebrtcRtpPort(),config.getMaxEncodedQueueSize());
        this.udpChannel.setChannelListener(this);

        // 服务统一分配固定线程，每个会话只在创建时选择一次
        int mediaThreadCount = config.getMediaThreadCount();
        this.mediaExecutorGroup = new DefaultEventExecutorGroup(
                mediaThreadCount,
                new DefaultThreadFactory("webrtc-media")
        );
        //注册webrtc的端点处理
        EndpointFactory.getInstance().registerEndpointCreator(ProtocolType.WEBRTC, () -> {
            try {
                if (stopped.get()) return null;
                RoomService instance = RoomService.getInstance();
                WebRtcEndpoint webRtcEndpoint = new WebRtcEndpoint(WebrtcService.this,mediaExecutorGroup.next());
                synchronized (lifecycleLock) {
                    if (stopped.get()) {
                        webRtcEndpoint.close();
                        return null;
                    }
                    endpoints.put(webRtcEndpoint.getMediaSession().getSessionId(), webRtcEndpoint);
                    instance.addEndpoint(webRtcEndpoint);
                    return webRtcEndpoint;
                }
            } catch (Exception e) {
                log.error(e.getMessage(), e);
                return null;
            }
        });


    }


    /**
     * 启动 UDP、专用发送线程和信令服务，并注册正常 JVM 退出时的清理入口。
     * @throws IOException UDP 初始化失败时抛出
     */
    public void start() throws IOException {
        this.udpChannel.start();
        this.websocketSignalingBootstrap.start();
        Runtime.getRuntime().addShutdownHook(new Thread(this::stop, "webrtc-shutdown"));
    }

    /**
     * 登记新信令连接，停止期间拒绝迟到连接。
     * @param context 信令通道
     */
    @Override
    public void onAction(ChannelHandlerContext context) {
        synchronized (lifecycleLock) {
            if (stopped.get()) {
                context.close();
                return;
            }
            wsSignalingConnectionMap.put(context, new WsSignalingConnection(context));
        }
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
     * @param context 会话传输上下文
     */
    @Override
    public void onIceInfo(TransportContext context) {
        synchronized (lifecycleLock) {
            if (stopped.get() || context.getSession().isClosed()) return;
            String ufrag = context.getLocal().ufrag();
            iceContextMap.put(ufrag, context);
            String remoteUfrag = context.getRemote().ufrag();
            iceContextMap.put(remoteUfrag, context);
        }
    }

    @Override
    public Optional<TransportContext> findByUfrag(String ufrag) {
        //在这里获取ice的上下文
        TransportContext transportContext = iceContextMap.get(ufrag);
        return Optional.ofNullable(transportContext);
    }

    /**
     * 创建或获取远端传输实例，成功提交媒体发送器绑定后才向收包线程发布索引。
     *
     * @param channelContext 远端通道上下文
     * @param transportContext ICE 认证关联的传输上下文
     */
    @Override
    public void onTransportContext(ChannelContext channelContext, TransportContext transportContext) {
        synchronized (lifecycleLock) {
            if (stopped.get() || transportContext.getSession().isClosed()) return;
            WebrtcTransportSession transportSession = webrtcNodeServerMap.get(channelContext);
            if (transportSession != null && !transportSession.getSessionId().equals(transportContext.getSession().getSessionId())) {
                transportSession.close();
                webrtcNodeServerMap.remove(channelContext);
                transportSession = null;
            }
            if (transportSession == null) {
                transportSession = new WebrtcTransportSession(channelContext, transportContext, executor);
                // 先提交绑定再发布索引，保证收包线程投递的媒体任务排在绑定之后
                if (!transportContext.getSession().bindMediaPacketSender(transportSession)) {
                    log.warn("绑定媒体发送器被拒绝，远端地址:{}", channelContext.getRemoteAddress());
                    transportSession.close();
                    return;
                }
                webrtcNodeServerMap.put(channelContext, transportSession);
            }
        }
    }

    /**
     * 移除已关闭会话的全部 ICE 和远端传输索引。
     * @param sessionId 已关闭会话
     */
    @Override
    public void onEndpointClosed(String sessionId) {
        synchronized (lifecycleLock) {
            endpoints.remove(sessionId);
            iceContextMap.values().removeIf(context -> context.getSession().getSessionId().equals(sessionId));
            webrtcNodeServerMap.entrySet().removeIf(entry -> {
                if (!entry.getValue().getSessionId().equals(sessionId)) return false;
                entry.getValue().close();
                removeChannelContext(entry.getKey());
                return true;
            });
        }
    }

    /**
     * 将 STUN 数据投递到独立线程，借用原始引用且不改变原始索引。
     * 保留的独立引用在任务结束、服务关闭跳过处理或提交失败时释放。
     * @param channelContext 远端通道上下文
     * @param packet 调用期间有效的原始 STUN 数据
     */
    private void submitStunPacket(ChannelContext channelContext, ByteBuf packet) {
        if (stopped.get()) return;
        ByteBuf retainedPacket = packet.retainedDuplicate();
        boolean submitted = false;
        try {
            stunExecutor.execute(() -> {
                try {
                    // 关闭期间只清理已接纳引用，不再处理认证或创建传输
                    if (!stopped.get()) iceProcessor.receiveProcess(channelContext, retainedPacket);
                } catch (Exception e) {
                    log.warn("STUN处理失败，远端地址:{}", channelContext.getRemoteAddress(), e);
                } finally {
                    retainedPacket.release();
                }
            });
            submitted = true;
        } catch (RejectedExecutionException e) {
            log.debug("STUN队列已满或执行器已关闭，丢弃数据，远端地址:{}", channelContext.getRemoteAddress());
        } finally {
            // 提交失败时执行器未接管，提交方释放额外引用，原始引用仍由服务接收入口管理
            if (!submitted) retainedPacket.release();
        }
    }

    /**
     * 停止服务并等待已接纳任务清理，只允许从外部控制线程调用，禁止工作线程阻塞等待自身。
     */
    public void stop() {
        for (io.netty.util.concurrent.EventExecutor executor : mediaExecutorGroup) {
            if (executor.inEventLoop()) {
                log.error("禁止从媒体执行器同步停止服务");
                return;
            }
        }
        ArrayList<WebRtcEndpoint> closing;
        synchronized (lifecycleLock) {
            if (!stopped.compareAndSet(false, true)) return;
            closing = new ArrayList<>(endpoints.values());
        }
        udpChannel.stopReceiving();
        synchronized (inboundLock) {
            // stopped 已置位；接收入口不能在停止后创建新的远端身份
            channelContextMap.values().forEach(UdpChannelContext::close);
            channelContextMap.clear();
        }
        // 接纳已停止，排队 STUN 跳过业务但仍释放引用，不能 shutdownNow 丢弃资源任务
        stunExecutor.shutdown();
        try {
            if (!stunExecutor.awaitTermination(5, TimeUnit.SECONDS)) log.warn("STUN任务未及时退出");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            log.warn("等待STUN任务退出被中断", e);
        }
        websocketSignalingBootstrap.stopAccepting();
        for (ChannelHandlerContext context : new ArrayList<>(wsSignalingConnectionMap.keySet())) {
            onClosed(context);
            context.close();
        }
        for (WebRtcEndpoint endpoint : closing) endpoint.close();
        CompletableFuture<?>[] futures = closing.stream()
                .map(endpoint -> ((WebrtcSession) endpoint.getMediaSession()).closeCompletion().toCompletableFuture())
                .toArray(CompletableFuture[]::new);
        try {
            CompletableFuture.allOf(futures).get(10, TimeUnit.SECONDS);
        } catch (Exception e) {
            if (e instanceof InterruptedException) Thread.currentThread().interrupt();
            log.warn("等待媒体会话关闭未完成", e);
        }
        // 已接纳的包清理完成后再终止共享媒体执行器，不能 shutdownNow 丢弃资源任务
        if (!mediaExecutorGroup.shutdownGracefully(0, 10, TimeUnit.SECONDS).awaitUninterruptibly(15000)) {
            log.warn("媒体执行器未在期限内关闭");
        }
        udpChannel.closeEncodedSending();
        executor.shutdown();
        try {
            if (!executor.awaitTermination(5, TimeUnit.SECONDS)) log.warn("DTLS握手任务未及时退出");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            log.warn("等待传输任务退出被中断", e);
        }
        udpChannel.stop();
        websocketSignalingBootstrap.stop();
    }

    /**
     * 从地址索引中移除指定身份，并关闭其发送能力，保留同地址后来创建的身份。
     * @param context 已关闭传输的远端上下文
     */
    private void removeChannelContext(ChannelContext context) {
        channelContextMap.remove(context.getRemoteAddress(), context);
        if (context instanceof UdpChannelContext udpContext) udpContext.close();
    }

    /**
     * 接管 UDP 原始引用，在接收线程记录到达时间并直接分流到 STUN 或所属 Session。
     * 不修改原始索引，所有路径释放原始引用；异步入口自行保留额外引用。
     * @param socketAddress 远端地址
     * @param packet 接管的一次缓冲区引用
     */
    @Override
    public void receive(InetSocketAddress socketAddress, ByteBuf packet) {
        long arrivalTimeNs = System.nanoTime();
        try {
            synchronized (inboundLock) {
                if (stopped.get() || !packet.isReadable()) return;
                UdpChannelContext context = channelContextMap.computeIfAbsent(socketAddress,
                        address -> new UdpChannelContext(udpChannel, address, this::encodeControlPacket));
                // STUN 尚未认证时可以没有 Session，使用稳定远端身份完成异步认证和回复
                if (iceProcessor.isStunMessage(packet)) {
                    submitStunPacket(context, packet);
                    return;
                }
                WebrtcTransportSession session = webrtcNodeServerMap.get(context);
                if (session != null) {
                    session.submitInboundPacket(new InboundPacket(context, arrivalTimeNs, packet));
                }
            }
        } catch (Exception e) {
            log.warn("UDP入站分流失败，远端地址:{}", socketAddress, e);
        } finally {
            packet.release();
        }
    }

    /**
     * 在 STUN 或 DTLS 调用线程同步编码控制数据，保持原有 send(BasePacket) 调用契约。
     * @param outboundPacket 借用的控制报文
     * @return 独立编码引用，调用方负责释放或移交；传输失效时返回 null
     */
    private ByteBuf encodeControlPacket(OutboundPacket outboundPacket) {
        ChannelContext context = outboundPacket.channelContext();
        BasePacket packet = outboundPacket.packet();
        if (packet instanceof StunMessage stunMessage) {
            return iceProcessor.sendProcess(context, stunMessage);
        }
        WebrtcTransportSession session = webrtcNodeServerMap.get(context);
        if (session == null) {
            log.debug("传输已移除，丢弃控制报文，远端地址:{}", context.getRemoteAddress());
            return null;
        }
        return session.sendProcess(outboundPacket);
    }
}
