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
 package cn.duxinglan.media.impl.webrtc.endpoint;

 import cn.duxinglan.ice.IceEndpoint;
 import cn.duxinglan.media.core.MediaSession;
 import cn.duxinglan.media.core.endpoint.Endpoint;
 import cn.duxinglan.media.core.signaling.SignalingConnection;
 import cn.duxinglan.media.impl.TransportContext;
 import cn.duxinglan.media.impl.context.InboundMediaContext;
 import cn.duxinglan.media.impl.context.MediaContext;
 import cn.duxinglan.media.impl.context.OutboundMediaContext;
 import cn.duxinglan.media.impl.signaling.sdp.RTCSessionDescriptionInit;
 import cn.duxinglan.media.impl.webrtc.MediaLineInfo;
 import cn.duxinglan.media.impl.webrtc.WebrtcSession;
 import cn.duxinglan.media.impl.webrtc.sdp.WebrtcProcessor;
 import cn.duxinglan.media.module.CacheModel;
 import cn.duxinglan.media.util.UUIDUtils;
 import cn.duxinglan.sdp.entity.IceInfo;
 import tools.jackson.databind.json.JsonMapper;
 import io.netty.util.concurrent.EventExecutor;
 import lombok.extern.slf4j.Slf4j;
 import java.util.concurrent.atomic.AtomicBoolean;
 import cn.duxinglan.room.RoomService;

 /**
  * WebRtcEndpoint 类是一个实现 WebRTC 通信的端点，它通过集成多个接口（Endpoint, WebrtcProcessor.IWebrtcProcessorEvent, WebrtcSession.SessionEvent），
  * 提供了对 WebRTC 信令、会话处理和媒体处理的支持。
  * 该类的主要作用是处理端点与远程客户端之间的 WebRTC 信令交换、负责 ICE 建立、媒体会话的创建和管理。
  */
 @Slf4j
 public class WebRtcEndpoint implements Endpoint, WebrtcProcessor.IWebrtcProcessorEvent, WebrtcSession.SessionEvent {


     private final String nodeId;

     private final WebrtcProcessor webrtcProcessor;

     private final WebrtcSession webrtcSession;

     private SignalingConnection connection;

     private final WebrtcProcessorEvent webrtcProcessorEvent;

     /** 用于处理 WebRTC 信令 JSON 的共享映射器。 */
     private final JsonMapper objectMapper = CacheModel.getObjectMapper();

     private final TransportContext transportContext;

     /** 端点关闭门闩，可从信令线程触发。 */
     private final AtomicBoolean closed = new AtomicBoolean();


     /**
      * 构造端点及固定执行器会话，构造完成后才发布给路由及信令。
      * @param webrtcProcessorEvent 服务生命周期及 ICE 事件入口
      * @param mediaExecutor 端点生命周期内固定的媒体执行器
      * @throws Exception 证书及传输初始化失败时抛出
      */
     public WebRtcEndpoint(WebrtcProcessorEvent webrtcProcessorEvent,
                           EventExecutor mediaExecutor) throws Exception {
         this.nodeId = UUIDUtils.createUUID();
         this.webrtcProcessorEvent = webrtcProcessorEvent;

         this.webrtcSession = new WebrtcSession(this,mediaExecutor);
         this.transportContext = new TransportContext(webrtcSession);
         webrtcProcessor = new WebrtcProcessor(this.transportContext.getDtlsKeyMaterial(), this);
     }

     /**
      * 在会话执行器中绑定信令并启动协商，使协商数据与媒体状态串行访问。
      * @param connection 信令连接
      */
     @Override
     public void bindConnection(SignalingConnection connection) {
         webrtcSession.executeMediaTask("绑定信令", () -> {
             if (closed.get()) return;
             this.connection = connection;
             init();
         });
     }

     /**
      * 在会话执行器中解除指定信令连接。
      * @param connection 待解除连接
      */
     @Override
     public void unbindConnection(SignalingConnection connection) {
         webrtcSession.executeMediaTask("解除信令", () -> {
             if (this.connection == connection) this.connection = null;
         });
     }


     private void init() {
         //这里要发送offer给客户端
         webrtcProcessor.init();
     }


     @Override
     public String getId() {
         return this.nodeId;
     }

     /**
      * 解析信令信封后将不可变 SDP 文本提交给所属会话。
      * @param msg 信令数据
      */
     @Override
     public void handleSignal(Object msg) {
         if (closed.get()) return;
         WebrtcNodeData webrtcNodeData = objectMapper.convertValue(msg, WebrtcNodeData.class);
         switch (webrtcNodeData.type()) {
             case NODE_OFFER:
             case NODE_ANSWER:
                 RTCSessionDescriptionInit rtcSessionDescriptionInit = objectMapper.convertValue(webrtcNodeData.data(), RTCSessionDescriptionInit.class);
                 webrtcSession.executeMediaTask("更新SDP", () -> {
                     if (!closed.get()) webrtcProcessor.setRemoteDescription(rtcSessionDescriptionInit);
                 });
         }

     }


     /** 幂等关闭端点，解除路由及传输索引，并安排会话资源清理。 */
     @Override
     public void close() {
         if (!closed.compareAndSet(false, true)) return;
         webrtcSession.release();
         RoomService.getInstance().removeEndpoint(this);
         webrtcProcessorEvent.onEndpointClosed(webrtcSession.getSessionId());
         webrtcSession.closeCompletion().whenComplete((ignored, failure) -> this.connection = null);
     }

     @Override
     public MediaSession getMediaSession() {
         return this.webrtcSession;
     }


     /**
      * 在所属会话中向有效信令连接发送应答。
      * @param answer SDP 应答
      */
     @Override
     public void onAnswer(RTCSessionDescriptionInit answer) {
         //发送应答
         log.debug("发送answer:{}", answer.sdp());
         WebrtcNodeData webrtcNodeData = new WebrtcNodeData(WebrtcNodeDataType.NODE_ANSWER, answer);
         if (!closed.get() && connection != null) connection.sendEndpointMessage(getId(), webrtcNodeData);
     }

     @Override
     public void onAddWebrtcProducer(MediaLineInfo mediaInfo) {
         //添加生产者

     }


     @Override
     public void onIceInfo(IceInfo localIceInfo, IceInfo remoteIceInfo) {
         IceEndpoint local = new IceEndpoint(localIceInfo.getUfrag(), localIceInfo.getPwd());
         IceEndpoint remote = new IceEndpoint(remoteIceInfo.getUfrag(), remoteIceInfo.getPwd());
         transportContext.setLocal(local);
         transportContext.setRemote(remote);
         webrtcProcessorEvent.onIceInfo(transportContext);
     }

     /**
      * 在所属会话中向有效信令连接发送协商请求。
      * @param offer SDP 请求
      */
     @Override
     public void onSendOffer(RTCSessionDescriptionInit offer) {
         WebrtcNodeData webrtcNodeData = new WebrtcNodeData(WebrtcNodeDataType.NODE_OFFER, offer);
         if (!closed.get() && connection != null) connection.sendEndpointMessage(getId(), webrtcNodeData);
     }


     @Override
     public void onRemoteMediaLinesParsed(MediaContext mediaContext) {
         log.info("接收到全量的媒体行更新");
         webrtcSession.onMediaLinesParsed(mediaContext);
     }


/*
     @Override
     public MediaLineInfo onAddSendMediaLineInfo(MediaInfoType type, MediaLineInfo.Info info) {
         return webrtcProcessor.onAddSendMediaLineInfo(type, info);
     }
*/

     @Override
     public OutboundMediaContext getOutboundMediaContext() {
         return webrtcProcessor.getOutboundMediaContext();
     }

     @Override
     public InboundMediaContext getInboundMediaContext() {
         return webrtcProcessor.getWebrtcSDPInboundMediaContext();
     }


     public interface WebrtcProcessorEvent {

         void onIceInfo(TransportContext context);

         /**
          * 移除端点关联的传输和 ICE 索引。
          * @param sessionId 关闭会话标识
          */
         void onEndpointClosed(String sessionId);
     }


 }
