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
 package cn.duxinglan.media.transport.udp;

 import cn.duxinglan.media.core.context.ChannelContext;
 import io.netty.buffer.ByteBuf;
 import lombok.extern.slf4j.Slf4j;

 import java.net.InetSocketAddress;
 import java.util.function.Function;

 /**
  * 单个远端的稳定传输身份，提供缓冲区分配和发送能力，不持有 Session 或协议状态。
  * 通过独立生命周期标记拒绝关闭后的提交，发送热路径不获取上下文监视器。
  * 与关闭并发接纳的包由 UDP 唯一消费者检查并释放。
  */
 @Slf4j
 public final class UdpChannelContext implements ChannelContext {

     /**
      * 共享的底层 UDP 通道，负责队列及网络发送。
      */
     private final UdpChannel channel;

     /**
      * 此身份对应的远端地址。
      */
     private final InetSocketAddress remoteAddress;

     /**
      * 服务提供的同步控制编码入口；不同远端可并发调用。
      */
     private final Function<OutboundPacket, ByteBuf> controlEncoder;

     /**
      * 当前远端独有的发送生命周期标记，不与同地址的新实例共享。
      */
     private final UdpChannel.SendOwner sendOwner = new UdpChannel.SendOwner();

     /**
      * 创建稳定的远端上下文。
      *
      * @param channel        底层 UDP 通道
      * @param remoteAddress  远端地址
      * @param controlEncoder 同步控制编码函数，返回的独立引用归调用方
      */
     public UdpChannelContext(UdpChannel channel, InetSocketAddress remoteAddress,
                              Function<OutboundPacket, ByteBuf> controlEncoder) {
         this.channel = channel;
         this.remoteAddress = remoteAddress;
         this.controlEncoder = controlEncoder;
     }

     /**
      * 获取此身份绑定的远端地址。
      *
      * @return 远端地址
      */
     @Override
     public InetSocketAddress getRemoteAddress() {
         return remoteAddress;
     }

     /**
      * 借用控制对象在调用线程编码并异步发送；本方法负责未移交的编码引用，输入由调用方管理。
      *
      * @param packet 调用期间有效的控制对象
      */
     @Override
     public void send(BasePacket packet) {
         if (sendOwner.isClosed()) {
             return;
         }
         ByteBuf encoded = null;
         boolean submitted = false;
         try {
             // 编码仍在业务调用线程执行，提交时再次检查发送方是否已经关闭
             encoded = controlEncoder.apply(new OutboundPacket(remoteAddress, packet, this));
             if (encoded != null) submitted = sendEncoded(encoded);
         } catch (Exception e) {
             log.warn("控制报文编码或提交失败，远端地址:{}", remoteAddress, e);
         } finally {
             if (!submitted && encoded != null) encoded.release();
         }
     }

     /**
      * 提交已编码数据，不修改索引或 retain；成功移交一次引用，失败时调用方仍负责释放。
      *
      * @param content 已编码数据
      * @return 是否被发送队列接纳
      */
     @Override
     public boolean sendEncoded(ByteBuf content) {
         if (sendOwner.isClosed()) {
             log.debug("远端已关闭，拒绝发送，远端地址:{}", remoteAddress);
             return false;
         }
         return channel.sendEncoded(sendOwner, remoteAddress, content);
     }

     /**
      * 标记此身份关闭，消费者异步释放积压包；不关闭共享通道，不影响同地址的新上下文。
      */
     public void close() {
         channel.discardPending(sendOwner);
     }

     /**
      * 分配调用方负责释放的缓冲区。
      *
      * @param length 初始容量，单位为字节
      * @return 新缓冲区
      */
     @Override
     public ByteBuf allocateByteBuf(int length) {
         return channel.allocateByteBuf(length);
     }

     /**
      * 分配调用方负责释放的默认容量缓冲区。
      *
      * @return 新缓冲区
      */
     @Override
     public ByteBuf allocateByteBuf() {
         return channel.allocateByteBuf();
     }
 }
