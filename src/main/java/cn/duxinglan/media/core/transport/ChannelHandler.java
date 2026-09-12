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
 package cn.duxinglan.media.core.transport;


 import cn.duxinglan.media.core.Channel;
 import cn.duxinglan.media.core.context.ChannelContext;
 import cn.duxinglan.media.transport.udp.BasePacket;
 import cn.duxinglan.media.transport.udp.ChannelListener;
 import cn.duxinglan.media.transport.udp.EncodedDatagram;
 import cn.duxinglan.media.transport.udp.InboundPacket;
 import cn.duxinglan.media.transport.udp.OutboundPacket;
 import io.netty.buffer.ByteBuf;
 import lombok.extern.slf4j.Slf4j;

 import java.net.InetSocketAddress;
 import java.util.ArrayDeque;
 import java.util.Deque;
 import java.util.Map;
 import java.util.concurrent.ConcurrentHashMap;

 /**
  * 在 UDP 接收线程同步分流入站数据，并由专用发送线程串行发送出站数据。
  * 入站监听器只允许执行轻量识别和异步投递，不应阻塞接收线程。
  * <p>
  * 入站接纳、分流与停止由 inboundLock 串行保护；监听器借用原始缓冲区，
  * 异步处理必须自行保留引用。方法返回后原始引用由本类释放。
  * 控制报文在调用线程同步编码，与媒体数据共用容量为 1024 的已编码数据报队列。
  * 编码监听器须支持不同通道并发调用；队列接纳、阻塞等待和关闭由 encodedSendLock 保护。
  * 服务启动时调用 startEncodedSending，关闭时调用 closeEncodedSending；关闭后不可重启。
  */
 @Slf4j
 public abstract class ChannelHandler implements ChannelListener {


     private final Channel channel;
     /** 保护入站接纳、同步分流与停止，确保停止返回后不再投递入站任务。 */
     private final Object inboundLock = new Object();
     /** 是否停止接纳 UDP 入站数据，受 inboundLock 保护。 */
     private boolean receivingStopped;

     /**
      * 已编码数据报的最大排队数量，单位为包，由入队逻辑检查此上限。
      */
     private static final int MAX_ENCODED_QUEUE_SIZE = 1024;

     /**
      * 保护已编码数据报队列及其运行、关闭状态的锁，网络发送应在锁外执行。
      */
     private final Object encodedSendLock = new Object();

     /**
      * 待发送的已编码数据报，所有访问均须持有 encodedSendLock。
      * ArrayDeque 本身不限制容量；成功入队后由发送端接管缓冲区的一次引用。
      */
     private final Deque<EncodedDatagram> encodedQueue = new ArrayDeque<>();

     /**
      * 专用发送线程是否已启动，读写均须持有 encodedSendLock；生命周期内只启动一次。
      */
     private boolean encodedSendStarted;

     /**
      * 是否停止接受已编码数据报，读写均须持有 encodedSendLock。
      */
     private boolean encodedSendClosed;

     private final Map<InetSocketAddress, ChannelContext> channelContextMap = new ConcurrentHashMap<>();

     /** 每个通道独立的平台发送线程，空队列时阻塞等待，不执行协议业务。 */
     private final Thread encodedSendThread;

     /** 关闭时等待发送线程退出的最长时间，单位为毫秒。 */
     private static final long SEND_THREAD_JOIN_TIMEOUT_MS = 5000;

     private final TransportListener transportListener;

     /**
      * 创建通道处理器及尚未启动的专用发送线程。
      * @param channel UDP 通道
      * @param transportListener 入站分流及控制报文编码监听器
      */
     protected ChannelHandler(Channel channel, TransportListener transportListener) {
         this.channel = channel;
         this.transportListener = transportListener;
         this.encodedSendThread = Thread.ofPlatform().name("webrtc-udp-send").unstarted(this::encodedOutRun);
         this.channel.setChannelListener(this);
     }

     /**
      * 启动专用发送线程，支持重复调用；关闭后不允许重新启动。
      * @throws IllegalThreadStateException 底层线程无法启动时抛出
      * @throws SecurityException 运行环境拒绝启动线程时抛出
      */
     public void startEncodedSending() {
         synchronized (encodedSendLock) {
             if (encodedSendClosed) {
                 log.warn("发送已关闭，不能重新启动发送线程");
                 return;
             }
             if (encodedSendStarted) return;
             try {
                 // 持锁启动，消费线程和提交方只能在启动状态提交后访问队列
                 encodedSendThread.start();
                 encodedSendStarted = true;
             } catch (RuntimeException e) {
                 encodedSendClosed = true;
                 log.error("启动UDP发送线程失败", e);
                 throw e;
             }
         }
     }


     private ChannelContext createChannelContext(InetSocketAddress socketAddress) {
         return new DefaultChannelContext(socketAddress);
     }


     /**
      * 持续消费已编码数据报；空队列时阻塞等待，发送和释放在锁外执行。
      * 单包异常不终止后续发送；线程退出时关闭接纳并清理剩余引用。
      */
     private void encodedOutRun() {
         try {
             while (true) {
                 EncodedDatagram datagram;
                 synchronized (encodedSendLock) {
                     // 与入队、关闭共用监视器，循环检查条件以处理虚假唤醒
                     while (encodedQueue.isEmpty() && !encodedSendClosed) {
                         encodedSendLock.wait();
                     }
                     if (encodedSendClosed) return;
                     datagram = encodedQueue.removeFirst();
                 }
                 try {
                     try {
                         // 数据已完成编码和加密，发送线程只执行 UDP 发送
                         channel.send(datagram.remoteAddress(), datagram.content());
                     } finally {
                         // 取出后当前线程独占该引用，发送失败也必须释放
                         datagram.content().release();
                     }
                 } catch (Exception e) {
                     log.warn("发送已编码数据报失败，远端地址:{}", datagram.remoteAddress(), e);
                 }
             }
         } catch (InterruptedException e) {
             Thread.currentThread().interrupt();
             log.warn("UDP发送线程等待被中断，停止发送", e);
         } finally {
             // 意外退出也停止接纳，避免数据继续进入无人消费的队列
             closeEncodedSending();
         }
     }

     /**
      * 停止接受已编码数据报，并释放尚未取出的排队数据；支持重复调用。
      * 已取出的数据报由发送线程完成发送及释放，外部调用最多等待线程退出 5 秒。
      * 使用通知唤醒空闲线程，不中断正在执行的 DatagramChannel 操作。
      * 本方法不关闭 UDP 通道，也不停止入站接纳；不得持有发送依赖的外部锁调用。
      */
     public void closeEncodedSending() {
         synchronized (encodedSendLock) {
             // 与入队和取包共用锁，关闭后不再接管新引用
             encodedSendClosed = true;
             encodedSendLock.notifyAll();
             EncodedDatagram datagram;
             while ((datagram = encodedQueue.pollFirst()) != null) {
                 try {
                     // 队列只释放尚未移交给消费任务的数据，避免重复释放在途包
                     datagram.content().release();
                 } catch (RuntimeException e) {
                     // 单个缓冲区释放失败不应阻断其余排队数据的清理
                     log.warn("关闭发送队列时释放数据报失败，远端地址:{}", datagram.remoteAddress(), e);
                 }
             }
         }
         // 锁外等待，且线程自身清理时不能等待自己
         if (Thread.currentThread() != encodedSendThread) {
             try {
                 encodedSendThread.join(SEND_THREAD_JOIN_TIMEOUT_MS);
                 if (encodedSendThread.isAlive()) log.warn("UDP发送线程未在期限内退出");
             } catch (InterruptedException e) {
                 Thread.currentThread().interrupt();
                 log.warn("等待UDP发送线程退出被中断", e);
             }
         }
     }

     /**
      * 在调用线程同步分流 UDP 数据，不修改缓冲区索引，并始终释放移交的原始引用。
      * 监听器需要异步处理时必须保留独立引用；关闭或分流失败时也会释放原始引用。
      * @param socketAddress 远端地址
      * @param packet 调用方移交的一次缓冲区引用
      */
     @Override
     public void receive(InetSocketAddress socketAddress, ByteBuf packet) {
         long arrivalTimeNs = System.nanoTime();
         try {
             synchronized (inboundLock) {
                 if (receivingStopped) return;
                 ChannelContext channelContext = channelContextMap.computeIfAbsent(socketAddress, this::createChannelContext);
                 // 收包线程只做分流，由监听器投递到 STUN 或所属 Session 的执行器
                 transportListener.read(new InboundPacket(channelContext, arrivalTimeNs, packet));
             }
         } catch (Exception e) {
             // 单包失败不能终止 UDP 接收循环
             log.warn("UDP入站分流失败，远端地址:{}", socketAddress, e);
         } finally {
             packet.release();
         }
     }

     /**
      * 停止入站接纳并清理地址索引；返回时同步分流已结束。
      * 已投递任务及其独立缓冲区引用由目标执行器清理，UDP 资源稍后由服务关闭。
      */
     public void stopReceiving() {
         synchronized (inboundLock) {
             receivingStopped = true;
             channelContextMap.clear();
         }
     }

     /**
      * 移除已关闭会话的通道索引，避免清除同地址的新实例。
      * @param context 已关闭的通道上下文
      */
     public void removeChannelContext(ChannelContext context) {
         channelContextMap.remove(context.getRemoteAddress(), context);
         synchronized (encodedSendLock) {
             if (context instanceof DefaultChannelContext local) local.sendClosed = true;
             // 远端关闭后丢弃尚未取出的密文，已取出数据由消费任务负责释放
             var iterator = encodedQueue.iterator();
             while (iterator.hasNext()) {
                 EncodedDatagram datagram = iterator.next();
                 if (datagram.remoteAddress().equals(context.getRemoteAddress())) {
                     iterator.remove();
                     datagram.content().release();
                 }
             }
         }
     }

     /** 提供远端地址、缓冲区分配、控制报文同步编码及统一异步数据报发送入口。 */
     public class DefaultChannelContext implements ChannelContext {

         private final InetSocketAddress remoteAddress;
         /** 当前远端是否已关闭发送，受 encodedSendLock 保护。 */
         private boolean sendClosed;

         public DefaultChannelContext(InetSocketAddress remoteAddress) {
             this.remoteAddress = remoteAddress;
         }

         @Override
         public InetSocketAddress getRemoteAddress() {
             return remoteAddress;
         }

         /**
          * 在调用线程同步编码 STUN/DTLS 控制对象，再提交到统一数据报发送队列。
          * 输入仅在调用期间借用，不接管其引用；媒体数据必须先在所属 Session 编码再使用 sendEncoded。
          * 编码结果成功提交后由队列释放，提交失败或异常时由本方法释放。
          * @param packet 调用期间有效的控制报文
          */
         @Override
         public void send(BasePacket packet) {
             synchronized (encodedSendLock) {
                 // 未启动或已关闭通道无需编码；编码期间发生关闭由 sendEncoded 再次检查
                 if (!encodedSendStarted || encodedSendClosed || sendClosed) {
                     log.debug("发送未启动或已关闭，丢弃控制报文，远端地址:{}", remoteAddress);
                     return;
                 }
             }
             ByteBuf encoded = null;
             boolean submitted = false;
             try {
                 // 编码在调用线程、锁外完成，UDP 发送统一由专用发送线程执行
                 encoded = transportListener.write(new OutboundPacket(remoteAddress, packet, this));
                 if (encoded != null) submitted = sendEncoded(encoded);
             } catch (Exception e) {
                 log.warn("控制报文编码或提交失败，远端地址:{}", remoteAddress, e);
             } finally {
                 // 队列满、未启动或关闭时仍由当前调用持有编码结果
                 if (!submitted && encoded != null) encoded.release();
             }
         }

         /**
          * 提交已编码数据报，不修改缓冲区索引，也不增加引用计数。
          * 成功时接管调用方的一次引用，调用方不得继续修改或释放缓冲区；
          * 未启动、队列满或关闭时返回失败，引用仍属于调用方，由调用方释放。
          *
          * @param content 已编码且调用期间有效的数据报
          * @return 是否成功移交给发送队列，不代表网络发送成功
          */
         @Override
         public boolean sendEncoded(ByteBuf content) {
             synchronized (encodedSendLock) {
                 if (!encodedSendStarted || encodedSendClosed || sendClosed) {
                     log.debug("发送未启动或已关闭，拒绝数据报，远端地址:{}", remoteAddress);
                     return false;
                 }
                 if (encodedQueue.size() >= MAX_ENCODED_QUEUE_SIZE) {
                     log.debug("发送队列已满，拒绝数据报，远端地址:{}", remoteAddress);
                     return false;
                 }

                 // 入队和通知与关闭共用锁，成功后引用由发送线程或关闭清理接管
                 encodedQueue.addLast(new EncodedDatagram(remoteAddress, content));
                 encodedSendLock.notifyAll();
                 return true;
             }
         }


         @Override
         public ByteBuf allocateByteBuf(int length) {
             return channel.allocateByteBuf(length);
         }

         @Override
         public ByteBuf allocateByteBuf() {
             return channel.allocateByteBuf();
         }
     }

     /** 定义收包线程的轻量分流入口和调用线程的控制报文编码入口。 */
     public interface TransportListener {

         /**
          * 在接收线程同步识别和投递数据，不得阻塞或直接执行协议处理。
          * 输入引用仅在调用期间有效，异步任务必须自行 retain 并负责释放。
          * @param inboundPacket 借用的入站数据，不得释放原始引用
          */
         void read(InboundPacket inboundPacket);


         /**
          * 在发送调用线程同步编码控制报文，须支持不同通道并发调用。
          * 输入仅在调用期间借用；编码失败时实现方负责释放尚未返回的缓冲区。
          * @param outboundPacket 待编码控制数据
          * @return 独立的编码结果，引用移交给调用方；无法编码时返回 null
          */
         ByteBuf write(OutboundPacket outboundPacket);
     }
 }
