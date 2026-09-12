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
import cn.duxinglan.media.core.transport.ChannelHandler;
import cn.duxinglan.media.impl.TransportContext;
import cn.duxinglan.media.impl.WebrtcTransportSession;
import cn.duxinglan.media.impl.ice.IceProcessor;
import cn.duxinglan.media.impl.signaling.WsSignalingConnection;
import cn.duxinglan.media.impl.signaling.webrtc.WebsocketSignalingBootstrap;
import cn.duxinglan.media.impl.webrtc.endpoint.WebRtcEndpoint;
import cn.duxinglan.media.transport.udp.BasePacket;
import cn.duxinglan.media.transport.udp.InboundPacket;
import cn.duxinglan.media.transport.udp.OutboundPacket;
import cn.duxinglan.media.transport.udp.UdpChannel;
import cn.duxinglan.room.RoomService;
import io.netty.buffer.ByteBuf;
import io.netty.channel.Channel;
import io.netty.channel.ChannelHandlerContext;
import io.netty.util.concurrent.DefaultEventExecutorGroup;
import io.netty.util.concurrent.DefaultThreadFactory;
import lombok.extern.slf4j.Slf4j;

import java.io.IOException;
import java.util.Map;
import java.util.Optional;
import java.util.ArrayList;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;
import cn.duxinglan.media.impl.webrtc.WebrtcSession;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;


/** 管理信令、独立 STUN 线程、固定媒体执行器、阻塞握手任务及 UDP 生命周期。 */
@Slf4j
public class WebrtcService implements ISignalingChannelEvent<ChannelHandlerContext>, WebRtcEndpoint.WebrtcProcessorEvent, IceProcessor.IceProcessorEvent {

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

    private final ChannelHandlerImpl channelHandler;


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
        this.udpChannel = new UdpChannel(config.getWebrtcRtpPort());
        this.channelHandler = new ChannelHandlerImpl(this.udpChannel);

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
        // UDP 资源就绪后启动唯一发送线程，再接纳新的信令会话
        this.channelHandler.startEncodedSending();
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
                channelHandler.removeChannelContext(entry.getKey());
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
            // 提交失败时执行器未接管，提交方释放额外引用，原始引用仍由 ChannelHandler 管理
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
        channelHandler.stopReceiving();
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
        channelHandler.closeEncodedSending();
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

    /** 为 UDP 通道连接服务内的协议分流器，并由基类管理专用发送线程。 */
    private class ChannelHandlerImpl extends ChannelHandler {
        /**
         * 创建尚未启动发送线程的通道处理器。
         * @param channel UDP 通道
         */
        public ChannelHandlerImpl(cn.duxinglan.media.core.Channel channel) {
            super(channel, new RtpTransportListener());
        }
    }

    /** 在 UDP 接收线程分流到 STUN 或 Session 执行器，在 STUN 或 DTLS 调用线程同步编码控制报文。 */
    private class RtpTransportListener implements ChannelHandler.TransportListener {
        /**
         * 轻量分流入站包，STUN 线程或所属 Session 接管额外引用；本方法不修改原始索引。
         * @param inboundPacket 借用的入站包
         */
        @Override
        public void read(InboundPacket inboundPacket) {
            ChannelContext channelContext = inboundPacket.getChannelContext();

            // STUN 认证前可能没有 Session 关联，独立投递到控制线程
            ByteBuf packet = inboundPacket.getPacket();
            if (!packet.isReadable()) return;
            if (iceProcessor.isStunMessage(packet)) {
                submitStunPacket(channelContext, packet);
                return;
            }

            WebrtcTransportSession transportSession =
                    webrtcNodeServerMap.get(channelContext);

            if (transportSession != null) {
                // 投递入口已负责拒绝日志和新增引用的释放
                transportSession.submitInboundPacket(inboundPacket);
            }
        }

        /**
         * 在调用线程同步编码控制报文；不同通道可并发调用，媒体包只允许在所属 Session 中编码。
         * @param outboundPacket 待编码控制数据
         * @return 调用方负责释放的输出，传输失效时为空
         */
        @Override
        public ByteBuf write(OutboundPacket outboundPacket) {
            ChannelContext channelContext = outboundPacket.channelContext();
            BasePacket packet = outboundPacket.packet();
            if (packet instanceof StunMessage stunMessage) {
                return iceProcessor.sendProcess(channelContext, stunMessage);
            }

            WebrtcTransportSession webrtcTransportSession = webrtcNodeServerMap.get(channelContext);
            if (webrtcTransportSession == null) {
                log.debug("传输已移除，丢弃控制报文，远端地址:{}", channelContext.getRemoteAddress());
                return null;
            }

            return webrtcTransportSession.sendProcess(outboundPacket);

        }


    }


}
