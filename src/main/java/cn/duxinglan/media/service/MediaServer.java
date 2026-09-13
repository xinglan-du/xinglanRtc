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

 import cn.duxinglan.media.config.WebrtcConfig;
 import cn.duxinglan.media.impl.signaling.webrtc.WebsocketSignalingBootstrap;
 import io.netty.channel.Channel;
 import lombok.extern.slf4j.Slf4j;

 import java.io.IOException;
 import java.util.List;


 /** 媒体服务启动和停止入口。 */
 @Slf4j
 public class MediaServer {

     private static volatile MediaServer instance;

     private final WebrtcConfig webrtcConfig;

     private WebsocketSignalingBootstrap websocketSignalingBootstrap;

     private volatile WebrtcService webrtcService;

     public static MediaServer getInstance(WebrtcConfig webrtcConfig) {
         if (instance == null) {
             synchronized (MediaServer.class) {
                 if (instance == null) {
                     instance = new MediaServer(webrtcConfig);
                 }
             }
         }
         return instance;
     }


     private MediaServer(WebrtcConfig webrtcConfig) {
         this.webrtcConfig = webrtcConfig;
     }


     public void startWebrtc() {
         if (webrtcService == null) {
             synchronized (MediaServer.class) {
                 if (webrtcService == null) {
                     webrtcService = new WebrtcService(webrtcConfig);
                 }
             }
         }
         try {
             webrtcService.start();
             log.info("webrtc服务启动成功");
         } catch (IOException e) {
             log.error("webrtc服务启动失败", e);
         }


     }


     public List<Channel> getAllChannels() {
//        Channel webrtcChannel = websocketSignalingBootstrap.getChannel();
         Channel[] channels = webrtcService.getChannels();
//        Channel webrtcMediaChannel = webRtcNettyBootstrap.getChannel();
         return List.of(channels/*, webrtcMediaChannel*/);
     }
     /** 在非媒体线程停止 WebRTC 服务并回收执行器和网络资源。 */
     public void stopWebrtc() {
         if (webrtcService != null) webrtcService.stop();
     }

 }
