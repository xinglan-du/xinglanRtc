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
 package cn.duxinglan.media.core;


 import cn.duxinglan.media.transport.udp.ChannelListener;
 import io.netty.buffer.ByteBuf;
 import lombok.extern.slf4j.Slf4j;

 import java.io.IOException;
 import java.net.InetSocketAddress;

 /**
  * 抽象类 Channel 是一个用于网络数据通信的基础组件，提供了数据缓冲区分配以及数据发送的接口。
  * 它还支持通过 ChannelListener 接口实现对接收到的数据包进行处理的功能。
  * <p>
  * 核心功能包括：
  * - 动态分配数据缓冲区，用于存储待发送或接收的数据。
  * - 发送数据到指定的远程地址。
  * - 提供接收到数据时的事件通知，通过绑定的 ChannelListener 实现数据处理逻辑。
  */
 @Slf4j
 public abstract class Channel {


     private final ChannelListener channelListener;

     public Channel(ChannelListener channelListener) {
         this.channelListener = channelListener;
     }

     public abstract ByteBuf allocateByteBuf(int length);

     public abstract ByteBuf allocateByteBuf();


     public abstract void start() throws IOException;

     public abstract void stop() throws IOException;

     public abstract void send(InetSocketAddress socketAddress, ByteBuf byteBuf) throws IOException;


     public void onReceive(InetSocketAddress remote, ByteBuf buf) {
         try {
             channelListener.onReceive(remote, buf);
         } catch (Exception e) {
             log.warn("UDP接收监听器失败，远端地址:{}", remote, e);
         }
     }
 }
