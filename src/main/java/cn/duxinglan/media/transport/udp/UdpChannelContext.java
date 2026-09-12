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
  * 同一实例监视器串行保护发送接纳和关闭；编码在锁外执行，结束后再次检查关闭状态。
  */
 @Slf4j
 public final class UdpChannelContext implements ChannelContext {
     /** 共享的底层 UDP 通道，负责队列及网络发送。 */
     private final UdpChannel channel;
     /** 此身份对应的远端地址。 */
     private final InetSocketAddress remoteAddress;
     /** 服务提供的同步控制编码入口；不同远端可并发调用。 */
     private final Function<OutboundPacket, ByteBuf> controlEncoder;
     /** 是否已停止发送，受当前实例监视器保护。 */
     private boolean closed;

     /**
      * 创建稳定的远端上下文。
      * @param channel 底层 UDP 通道
      * @param remoteAddress 远端地址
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
      * @return 远端地址
      */
     @Override
     public InetSocketAddress getRemoteAddress() { return remoteAddress; }

     /**
      * 借用控制对象在调用线程编码并异步发送；本方法负责未移交的编码引用，输入由调用方管理。
      * @param packet 调用期间有效的控制对象
      */
     @Override
     public void send(BasePacket packet) {
         synchronized (this) { if (closed) return; }
         ByteBuf encoded = null;
         boolean submitted = false;
         try {
             // 编码可能访问服务状态，不能持有上下文锁，避免和关闭路径形成锁环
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
      * @param content 已编码数据
      * @return 是否被发送队列接纳
      */
     @Override
     public synchronized boolean sendEncoded(ByteBuf content) {
         if (closed) {
             log.debug("远端已关闭，拒绝发送，远端地址:{}", remoteAddress);
             return false;
         }
         return channel.sendEncoded(this, remoteAddress, content);
     }

     /** 关闭此身份并清理其排队数据；不关闭共享 UDP 通道，不影响同地址的新上下文。 */
     public synchronized void close() {
         closed = true;
         // 和入队持有同一上下文锁，防止清理后又有该身份的数据入队
         channel.discardPending(this);
     }

     /**
      * 分配调用方负责释放的缓冲区。
      * @param length 初始容量，单位为字节
      * @return 新缓冲区
      */
     @Override
     public ByteBuf allocateByteBuf(int length) { return channel.allocateByteBuf(length); }

     /**
      * 分配调用方负责释放的默认容量缓冲区。
      * @return 新缓冲区
      */
     @Override
     public ByteBuf allocateByteBuf() { return channel.allocateByteBuf(); }
 }
