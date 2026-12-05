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
 package cn.duxinglan.media.impl.signaling.webrtc.handler;

 import cn.duxinglan.media.core.signaling.ISignalingChannelEvent;
 import cn.duxinglan.media.core.signaling.SignalMessage;
 import cn.duxinglan.media.module.CacheModel;
 import tools.jackson.databind.json.JsonMapper;
 import io.netty.channel.ChannelHandlerContext;
 import io.netty.channel.SimpleChannelInboundHandler;
 import io.netty.handler.codec.http.websocketx.TextWebSocketFrame;
 import io.netty.handler.codec.http.websocketx.WebSocketFrame;

 /**
  * WebrtcNodeHandle 类是一个 WebSocket 信令处理器，用于处理 WebRTC 信令通道的 WebSocket 帧。
  * 它继承自 SimpleChannelInboundHandler<WebSocketFrame>，实现了通过信令通道事件的方式处理 WebRTC 信令数据。
  * <p>
  * 此类的职责包括：
  * 1. 监听信令通道的状态变化（激活和关闭）。
  * 2. 接收信令数据并将其解析为 SignalMessage 对象。
  * 3. 调用 ISignalingChannelEvent 实现类的方法，处理信令数据和通道状态。
  * <p>
  * 构造函数需要一个 ISignalingChannelEvent 接口实例，作为信令处理的回调。
  */
 public class WebrtcNodeHandle extends SimpleChannelInboundHandler<WebSocketFrame> {

     /** 用于处理 WebRTC 信令 JSON 的共享映射器。 */
     private final JsonMapper objectMapper = CacheModel.getObjectMapper();

     private ChannelHandlerContext ctx;

     private final ISignalingChannelEvent<ChannelHandlerContext> signalingTransportEvent;

     public WebrtcNodeHandle(ISignalingChannelEvent<ChannelHandlerContext> signalingTransportEvent) {
         this.signalingTransportEvent = signalingTransportEvent;
     }


     @Override
     public void channelActive(ChannelHandlerContext ctx) throws Exception {
         this.ctx = ctx;
         signalingTransportEvent.onAction(ctx);
         super.channelActive(ctx);
     }

     @Override
     protected void channelRead0(ChannelHandlerContext ctx, WebSocketFrame msg) throws Exception {
         if (msg instanceof TextWebSocketFrame textWebSocketFrame) {
             SignalMessage signalMessage = objectMapper.readValue(textWebSocketFrame.text(), SignalMessage.class);
             signalingProcessor(signalMessage, ctx);
         }
     }

     @Override
     public void channelInactive(ChannelHandlerContext ctx) throws Exception {
         super.channelInactive(ctx);
         signalingTransportEvent.onClosed(ctx);
     }


     /**
      * 处理信令消息的方法。
      * 此方法接收信令消息和通道上下文，并通过信令通道事件的实现逻辑对消息进行处理。
      *
      * @param signalMessage 信令消息对象，包含信令类型（SignalingType）和附带的数据（Object），
      *                      用于描述当前信令的具体行为。
      * @param ctx           通道的上下文对象，表示信令传输的具体通道状态，包含信令处理所需的环境信息。
      */
     private void signalingProcessor(SignalMessage signalMessage, ChannelHandlerContext ctx) {
         signalingTransportEvent.handleSignalingData(ctx, signalMessage);
     }


 }
