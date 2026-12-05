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
 package cn.duxinglan.media.impl.signaling;


 import cn.duxinglan.media.core.signaling.SignalMessage;
 import cn.duxinglan.media.core.signaling.SignalingConnection;
 import cn.duxinglan.media.module.CacheModel;
 import tools.jackson.core.JacksonException;
 import tools.jackson.databind.json.JsonMapper;
 import io.netty.channel.ChannelHandlerContext;
 import io.netty.handler.codec.http.websocketx.TextWebSocketFrame;
 import lombok.extern.slf4j.Slf4j;

 /**
  * 通过 WebSocket 将信令消息作为 JSON 文本发送。
  */
 @Slf4j
 public class WsSignalingConnection extends SignalingConnection {

     private final ChannelHandlerContext ctx;

     /** 用于处理 信令 JSON 的共享映射器。 */
     private final JsonMapper objectMapper = CacheModel.getObjectMapper();

     public WsSignalingConnection(ChannelHandlerContext ctx) {
         this.ctx = ctx;
     }


     /**
      * 将信令消息序列化后写入 WebSocket 通道。
      * @param msg 待发送的信令消息
      */
     @Override
     protected void sendSignal(SignalMessage msg) {
         try {
             // 只有完整序列化成功后才将文本帧交给 Netty。
             String message = objectMapper.writeValueAsString(msg);
             ctx.writeAndFlush(new TextWebSocketFrame(message));
         } catch (JacksonException e) {
             log.error(e.getMessage(), e);
         }
     }
 }
