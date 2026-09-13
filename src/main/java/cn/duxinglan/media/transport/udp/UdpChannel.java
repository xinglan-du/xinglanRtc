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

 import cn.duxinglan.media.core.Channel;
 import io.netty.buffer.ByteBuf;
 import io.netty.buffer.Unpooled;
 import lombok.extern.slf4j.Slf4j;

 import java.io.IOException;
 import java.net.InetSocketAddress;
 import java.nio.ByteBuffer;
 import java.nio.channels.DatagramChannel;
 import java.nio.channels.SelectionKey;
 import java.nio.channels.Selector;
 import java.util.Iterator;
 import java.util.concurrent.ArrayBlockingQueue;
 import java.util.concurrent.BlockingQueue;
 import java.util.ArrayList;
 import java.util.List;

 /**
  * 使用 Java NIO 管理 UDP 收发资源，一个接收线程和一个发送线程分别处理网络 I/O。
  * 接收监听器只做轻量分流并接管原始引用；发送入口只接受已编码数据，不识别业务协议。
  * 有界阻塞队列使用 offer 接纳数据、take 等待数据，队列内部负责并发和唤醒。
  * 提交与关闭通过短临界区协调，网络发送不持有生命周期锁；关闭后不支持重新启动。
  */
 @Slf4j
 public class UdpChannel extends Channel {
     /**
      * 接收线程使用的就绪事件选择器，在 start 中初始化。
      */
     private Selector selector;
     /**
      * 两个 I/O 线程共享的非阻塞 UDP 通道。
      */
     private DatagramChannel channel;
     /**
      * 接收循环运行标志，停止线程写入、接收线程读取。
      */
     private volatile boolean running;
     /**
      * 本地监听端口。
      */
     private final int port;
     /**
      * 唯一接收线程，构造时创建、启动时运行。
      */
     private final Thread receiveThread;

     /**
      * 唯一发送线程，空队列时阻塞等待。
      */
     private final Thread sendThread;

     /**
      * 生命周期是否已经关闭，受当前实例监视器保护。
      */
     private boolean closed;

     /**
      * 是否已经尝试启动，受当前实例监视器保护，避免停止接收后覆盖尚存的资源。
      */
     private boolean started;

     /**
      * 单个 UDP 接收缓冲区容量，单位为字节，沿用现有报文限制。
      */
     private static final int RECEIVE_BUFFER_SIZE = 1500;

     /**
      * 等待 I/O 线程退出的最长时间，单位为毫秒。
      */
     private static final long SEND_THREAD_JOIN_TIMEOUT_MS = 5000;
     /**
      * 保护启动、关闭检查与 offer 的原子性，不在此锁内等待队列空位或执行网络发送。
      */
     private final Object sendLifecycleLock = new Object();

     /**
      * 容量严格等于配置值的阻塞队列，提交不等待空位，唯一发送线程阻塞取包。
      */
     private final BlockingQueue<PendingDatagram> sendQueue;

     /**
      * 发送线程启动标志，在启动完成后发布给提交线程。
      */
     private volatile boolean encodedSendStarted;
     /**
      * 全局关闭标记，由生命周期锁保护写入，发送线程在取包后读取。
      */
     private volatile boolean encodedSendClosed;

     /**
      * 仅用于唤醒 take 的停止标记，不持有缓冲区，必须按对象身份识别且不得发送或释放。
      */
     private static final PendingDatagram STOP_SENDING = new PendingDatagram(null, null);

     /**
      * 不透明的发送方生命周期标记；每个远端上下文持有独立实例。
      * 已开始发送的数据不撤回，标记关闭后未发送的包由唯一消费者释放。
      */
     public static final class SendOwner {
         /**
          * 跨线程可见的关闭状态，只能从未关闭变为关闭。
          */
         private volatile boolean closed;

         /**
          * 查询发送方是否已经关闭。
          *
          * @return 是否已停止发送
          */
         public boolean isClosed() {
             return closed;
         }
     }

     /**
      * 以不透明身份区分同一地址的不同时期发送方，传输层不访问其业务状态。
      *
      * @param owner    独立的发送方生命周期标记，仅停止标记为 null
      * @param datagram 目标地址及队列接管的缓冲区，仅停止标记为 null
      */
     private record PendingDatagram(SendOwner owner, EncodedDatagram datagram) {
     }

     /**
      * 创建尚未启动的 UDP 收发线程。
      *
      * @param port                本地监听端口
      * @param maxEncodedQueueSize 最大排队包数，必须为正整数
      * @param channelListener     接管接收缓冲区引用的监听器
      * @throws IllegalArgumentException 队列容量非正数
      */
     public UdpChannel(int port, int maxEncodedQueueSize, ChannelListener channelListener) {
         super(channelListener);
         if (maxEncodedQueueSize <= 0) {
             log.error("UDP发送队列容量必须为正数，port:{}, capacity:{}", port, maxEncodedQueueSize);
             throw new IllegalArgumentException("UDP send queue capacity must be positive");
         }
         this.port = port;
         sendQueue = new ArrayBlockingQueue<>(maxEncodedQueueSize);
         receiveThread = Thread.ofPlatform().name("webrtc-udp-receive").unstarted(this::receive);
         sendThread = Thread.ofPlatform().name("webrtc-udp-send").unstarted(this::encodedOutRun);
     }

     /**
      * 初始化 UDP 资源，先启动发送线程再启动接收线程；重复启动不产生额外线程。
      *
      * @throws IOException      UDP 初始化失败
      * @throws RuntimeException 底层线程或资源初始化无法继续
      */
     public synchronized void start() throws IOException {
         if (closed) {
             log.warn("UDP已关闭，拒绝重新启动，端口:{}", port);
             return;
         }
         if (started) {
             if (!running) {
                 log.warn("UDP接收已停止，拒绝重新启动，端口:{}", port);
             }
             return;
         }
         started = true;
         try {
             channel = DatagramChannel.open();
             channel.configureBlocking(false);
             channel.bind(new InetSocketAddress(port));
             selector = Selector.open();
             channel.register(selector, SelectionKey.OP_READ);
             synchronized (sendLifecycleLock) {
                 if (encodedSendClosed) {
                     log.warn("UDP发送已关闭，不能启动，端口:{}", port);
                     throw new IOException("UDP sending is already closed");
                 }
                 sendThread.start();
                 encodedSendStarted = true;
             }
             // 发送资源就绪后才允许接收线程向业务层投递
             running = true;
             receiveThread.start();
         } catch (IOException | RuntimeException e) {
             log.error("启动UDP收发失败，端口:{}", port, e);
             stop();
             throw e;
         }
     }

     /**
      * 停止接收并唤醒 Selector，等待接收线程退出；保留发送能力供服务清理使用。
      */
     public synchronized void stopReceiving() {
         running = false;
         if (selector != null) {
             selector.wakeup();
         }
         if (Thread.currentThread() != receiveThread) {
             try {
                 receiveThread.join(SEND_THREAD_JOIN_TIMEOUT_MS);
                 if (receiveThread.isAlive()) {
                     log.warn("UDP接收线程未及时退出，端口:{}", port);
                 }
             } catch (InterruptedException e) {
                 Thread.currentThread().interrupt();
                 log.warn("等待UDP接收线程退出被中断，端口:{}", port, e);
             }
         }
     }

     /**
      * 停止两个 I/O 线程并清理队列和网络资源；只能由外部生命周期线程调用。
      */
     public synchronized void stop() {
         closed = true;
         stopReceiving();
         closeSending();
         // 分别关闭资源，某个资源失败不能阻止另一个资源释放
         try {
             if (channel != null) {
                 channel.close();
             }
         } catch (IOException e) {
             log.warn("关闭UDP通道失败，端口:{}", port, e);
         }
         try {
             if (selector != null) {
                 selector.close();
             }
         } catch (IOException e) {
             log.warn("关闭UDP选择器失败，端口:{}", port, e);
         }
     }

     /**
      * 接收线程等待可读事件并逐包移交业务监听器，不执行协议解析或密码学操作。
      */
     public void receive() {
         try {
             while (running) {
                 selector.select();
                 Iterator<SelectionKey> it = selector.selectedKeys().iterator();
                 while (running && it.hasNext()) {
                     SelectionKey key = it.next();
                     it.remove();
                     if (key.isValid() && key.isReadable()) {
                         handleRead(channel);
                     }
                 }
             }
         } catch (IOException | RuntimeException e) {
             log.error("UDP接收循环退出，端口:{}", port, e);
         }
     }

     /**
      * 接收一个数据报；成功回调后原始引用归监听器，读取失败或没有监听器时本方法释放。
      *
      * @param channel 可读的 UDP 通道
      * @throws IOException 底层接收失败
      */
     private void handleRead(DatagramChannel channel) throws IOException {
         ByteBuf buf = Unpooled.directBuffer(RECEIVE_BUFFER_SIZE);
         ByteBuffer nioBuffer = buf.nioBuffer(0, buf.capacity());
         InetSocketAddress remote = (InetSocketAddress) channel.receive(nioBuffer);
         if (remote == null) {
             buf.release();
             return;
         }
         buf.writerIndex(nioBuffer.position());
         onReceive(remote, buf);
     }

     /**
      * 并发接纳已编码数据，不修改索引或 retain；成功后消费者负责释放，失败由调用方释放。
      * 容量满时立即拒绝，不等待空位；关闭检查与入队串行，避免清理后迟到入队。
      *
      * @param owner         独立发送方生命周期标记
      * @param remoteAddress 目标地址
      * @param content       调用方移交的一次已编码缓冲区引用
      * @return 是否接管引用，不表示网络发送成功
      */
     public boolean sendEncoded(SendOwner owner, InetSocketAddress remoteAddress, ByteBuf content) {
         boolean offered;
         synchronized (sendLifecycleLock) {
             // 只把关闭检查和非阻塞 offer 组成原子操作，消费者 take 不获取此锁
             if (!encodedSendStarted || encodedSendClosed || owner.isClosed()) {
                 return false;
             }
             offered = sendQueue.offer(new PendingDatagram(owner, new EncodedDatagram(remoteAddress, content)));
         }
         if (!offered) log.debug("UDP发送队列已满，拒绝入队，远端地址:{}", remoteAddress);
         return offered;
     }

     /**
      * 标记发送方关闭，排队数据由消费者取出时释放，不等待清理完成。
      * 已通过消费者关闭检查的在途包可能完成一次发送，同地址新身份不受影响。
      *
      * @param owner 要关闭的发送方身份
      */
     public void discardPending(SendOwner owner) {
         owner.closed = true;
     }

     /**
      * 使用 take 阻塞等待数据，收到停止标记退出；网络发送和释放不持有生命周期锁。
      * 远端关闭或全局关闭时丢弃数据，异常退出时停止接纳并清理剩余引用。
      */
     private void encodedOutRun() {
         try {
             while (true) {
                 PendingDatagram pending = sendQueue.take();
                 if (pending == STOP_SENDING) {
                     return;
                 }
                 try {
                     if (!encodedSendClosed && !pending.owner().isClosed()) {
                         send(pending.datagram().remoteAddress(), pending.datagram().content());
                     }
                 } catch (Exception e) {
                     log.warn("发送UDP数据报失败，远端地址:{}", pending.datagram().remoteAddress(), e);
                 } finally {
                     releasePending(pending);
                 }
             }
         } catch (InterruptedException e) {
             Thread.currentThread().interrupt();
             log.warn("UDP发送线程等待被中断，停止发送，port:{}", port, e);
         } finally {
             requestSendingClose();
             // 异常退出可能未消费停止标记；重复清理不会接管已经取出的包
             finishSending();
         }
     }

     /**
      * 原子停止接纳并取出积压包，再投递停止标记唤醒 take；锁外释放取出的引用。
      * 不通过 interrupt 唤醒，避免中断 DatagramChannel 导致共享收发通道关闭。
      */
     private void requestSendingClose() {
         List<PendingDatagram> discarded = new ArrayList<>();
         synchronized (sendLifecycleLock) {
             if (encodedSendClosed) {
                 return;
             }
             encodedSendClosed = true;
             // 提交方也持有此锁，排空后至少留出一个位置，关闭后不再有数据入队
             sendQueue.drainTo(discarded);
             if (encodedSendStarted) {
                 sendQueue.add(STOP_SENDING);
             }
         }
         for (PendingDatagram pending : discarded) {
             releasePending(pending);
         }
     }

     /**
      * 发送线程退出时清理队列残留；阻塞队列原子取出元素，不会重复释放关闭方取出的数据。
      */
     private void finishSending() {
         PendingDatagram pending;
         while ((pending = sendQueue.poll()) != null) releasePending(pending);
     }

     /**
      * 释放已从队列移交的单次引用；停止标记没有缓冲区，直接跳过。
      *
      * @param pending 当前调用方独占的队列元素
      */
     private void releasePending(PendingDatagram pending) {
         if (pending == STOP_SENDING) return;
         try {
             pending.datagram().content().release();
         } catch (RuntimeException e) {
             log.warn("释放UDP发送引用失败，远端地址:{}", pending.datagram().remoteAddress(), e);
         }
     }

     /**
      * 停止接纳、释放积压数据并唤醒发送线程，外部调用最多等待其退出 5 秒。
      * 已取出的在途包仍由发送线程释放；等待超时仅记录日志，不重复释放在途引用。
      * 不关闭 UDP 通道或停止接收，不中断正在进行的 DatagramChannel 操作。
      */
     public void closeSending() {
         requestSendingClose();
         if (Thread.currentThread() != sendThread) {
             try {
                 sendThread.join(SEND_THREAD_JOIN_TIMEOUT_MS);
                 if (sendThread.isAlive()) log.warn("UDP发送线程未在期限内退出，仍在清理");
             } catch (InterruptedException e) {
                 Thread.currentThread().interrupt();
                 log.warn("等待UDP发送线程退出被中断", e);
             }
         }
     }

     /**
      * 分配由调用方持有并释放的缓冲区。
      *
      * @param length 初始容量，单位为字节
      * @return 新分配的缓冲区
      */
     @Override
     public ByteBuf allocateByteBuf(int length) {
         return Unpooled.buffer(length);
     }

     /**
      * 分配由调用方持有并释放的默认容量缓冲区。
      *
      * @return 新分配的缓冲区
      */
     @Override
     public ByteBuf allocateByteBuf() {
         return Unpooled.buffer();
     }

     /**
      * 尝试发送完整 UDP 数据报，不修改或释放输入缓冲区。
      *
      * @param remoteAddress 目标地址
      * @param byteBuf       调用期间有效的已编码数据
      * @throws IOException 网络发送失败或非阻塞通道当前无法发送时抛出
      */
     @Override
     public void send(InetSocketAddress remoteAddress, ByteBuf byteBuf) throws IOException {
         int expectedLength = byteBuf.readableBytes();
         int sent = this.channel.send(byteBuf.nioBuffer(), remoteAddress);
         if (sent != expectedLength) {
             // UDP 过载时明确丢弃并上报失败，不能把返回 0 当作成功发送
             log.warn("UDP未发送完整数据报，远端地址:{}, 期望长度:{}, 实际:{}", remoteAddress, expectedLength, sent);
             throw new IOException("UDP datagram was not sent completely");
         }
     }


 }
