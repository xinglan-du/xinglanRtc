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
 import java.util.ArrayDeque;
 import java.util.Deque;
 import java.util.Iterator;

 /**
  * 使用 Java NIO 管理 UDP 收发资源，一个接收线程和一个发送线程分别处理网络 I/O。
  * 接收监听器只做轻量分流并接管原始引用；发送入口只接受已编码数据，不识别业务协议。
  * 发送队列有界，所有队列操作由 encodedSendLock 保护；关闭后不支持重新启动。
  */
 @Slf4j
 public class UdpChannel extends Channel implements Runnable {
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
     private final Thread thread;
     /**
      * 唯一发送线程，空队列时阻塞等待。
      */
     private final Thread encodedSendThread;
     /**
      * 生命周期是否已经关闭，受当前实例监视器保护。
      */
     private boolean closed;
     /**
      * 是否已经尝试启动，受当前实例监视器保护，避免停止接收后覆盖尚存的资源。
      */
     private boolean started;

     /**
      * 最大待发送包数，不包含已经取出的一个在途包。
      */
     private final int maxEncodedQueueSize;

     /**
      * 单个 UDP 接收缓冲区容量，单位为字节，沿用现有报文限制。
      */
     private static final int RECEIVE_BUFFER_SIZE = 1500;

     /**
      * 等待 I/O 线程退出的最长时间，单位为毫秒。
      */
     private static final long SEND_THREAD_JOIN_TIMEOUT_MS = 5000;
     /**
      * 保护发送队列、启动及关闭状态，网络发送在锁外执行。
      */
     private final Object encodedSendLock = new Object();
     /**
      * 接管成功提交的一次引用，所有访问均持有 encodedSendLock。
      */
     private final Deque<PendingDatagram> encodedQueue = new ArrayDeque<>();
     /**
      * 发送线程是否已经启动，受 encodedSendLock 保护。
      */
     private boolean encodedSendStarted;
     /**
      * 是否停止接纳发送，受 encodedSendLock 保护。
      */
     private boolean encodedSendClosed;

     /**
      * 以不透明身份区分同一地址的不同时期发送方，传输层不访问其业务状态。
      *
      * @param owner    发送方身份，使用引用相等比较
      * @param datagram 目标地址及队列接管的缓冲区
      */
     private record PendingDatagram(Object owner, EncodedDatagram datagram) {
     }

     /**
      * 创建尚未启动的 UDP 收发线程。
      *
      * @param port 本地监听端口
      */
     public UdpChannel(int port, int maxEncodedQueueSize) {
         this.port = port;
         this.maxEncodedQueueSize = maxEncodedQueueSize;
         thread = Thread.ofPlatform().name("webrtc-udp-receive").unstarted(this);
         encodedSendThread = Thread.ofPlatform().name("webrtc-udp-send").unstarted(this::encodedOutRun);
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
             if (!running) log.warn("UDP接收已停止，拒绝重新启动，端口:{}", port);
             return;
         }
         started = true;
         try {
             channel = DatagramChannel.open();
             channel.configureBlocking(false);
             channel.bind(new InetSocketAddress(port));
             selector = Selector.open();
             channel.register(selector, SelectionKey.OP_READ);
             synchronized (encodedSendLock) {
                 if (encodedSendClosed) {
                     log.warn("UDP发送已关闭，不能启动，端口:{}", port);
                     throw new IOException("UDP sending is already closed");
                 }
                 encodedSendThread.start();
                 encodedSendStarted = true;
             }
             // 发送资源就绪后才允许接收线程向业务层投递
             running = true;
             thread.start();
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
         if (selector != null) selector.wakeup();
         if (Thread.currentThread() != thread) {
             try {
                 thread.join(SEND_THREAD_JOIN_TIMEOUT_MS);
                 if (thread.isAlive()) log.warn("UDP接收线程未及时退出，端口:{}", port);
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
         closeEncodedSending();
         // 分别关闭资源，某个资源失败不能阻止另一个资源释放
         try {
             if (channel != null) channel.close();
         } catch (IOException e) {
             log.warn("关闭UDP通道失败，端口:{}", port, e);
         }
         try {
             if (selector != null) selector.close();
         } catch (IOException e) {
             log.warn("关闭UDP选择器失败，端口:{}", port, e);
         }
     }

     /**
      * 接收线程等待可读事件并逐包移交业务监听器，不执行协议解析或密码学操作。
      */
     @Override
     public void run() {
         try {
             while (running) {
                 selector.select();
                 Iterator<SelectionKey> it = selector.selectedKeys().iterator();
                 while (running && it.hasNext()) {
                     SelectionKey key = it.next();
                     it.remove();
                     if (key.isValid() && key.isReadable()) handleRead(channel);
                 }
             }
         } catch (IOException | RuntimeException e) {
             log.error("UDP接收循环退出，端口:{}", port, e);
         } finally {
             running = false;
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
         boolean transferred = false;
         try {
             ByteBuffer nioBuffer = buf.nioBuffer(0, buf.capacity());
             InetSocketAddress remote = (InetSocketAddress) channel.receive(nioBuffer);
             if (remote == null) return;
             buf.writerIndex(nioBuffer.position());
             ChannelListener listener = getChannelListener();
             if (listener == null) return;
             // 从调用入口起监听器接管引用，即使回调失败也不得由两方重复释放
             transferred = true;
             try {
                 listener.receive(remote, buf);
             } catch (Exception e) {
                 log.warn("UDP接收监听器失败，远端地址:{}", remote, e);
             }
         } finally {
             if (!transferred) buf.release();
         }
     }

     /**
      * 非阻塞接纳已编码数据，不修改索引或 retain；成功后本通道负责释放，失败由调用方释放。
      * 调用方须将同一 owner 的接纳与关闭串行化，关闭后禁止再次提交该身份。
      *
      * @param owner         不透明发送方身份
      * @param remoteAddress 目标地址
      * @param content       已编码数据及调用方移交的一次引用
      * @return 是否接纳，不表示网络发送成功
      */
     public boolean sendEncoded(Object owner, InetSocketAddress remoteAddress, ByteBuf content) {
         synchronized (encodedSendLock) {
             if (!encodedSendStarted || encodedSendClosed || encodedQueue.size() >= maxEncodedQueueSize) {
                 log.debug("UDP发送未就绪、已关闭或队列已满，远端地址:{}", remoteAddress);
                 return false;
             }
             encodedQueue.addLast(new PendingDatagram(owner, new EncodedDatagram(remoteAddress, content)));
             encodedSendLock.notifyAll();
             return true;
         }
     }

     /**
      * 丢弃指定发送方尚未取出的数据，不影响同地址其他身份或已经取出的在途包。
      *
      * @param owner 已停止提交的不透明发送方身份
      */
     public void discardPending(Object owner) {
         synchronized (encodedSendLock) {
             var iterator = encodedQueue.iterator();
             while (iterator.hasNext()) {
                 PendingDatagram pending = iterator.next();
                 if (pending.owner() != owner) continue;
                 iterator.remove();
                 try {
                     pending.datagram().content().release();
                 } catch (RuntimeException e) {
                     log.warn("释放远端排队数据失败，远端地址:{}", pending.datagram().remoteAddress(), e);
                 }
             }
         }
     }

     /**
      * 持续消费已编码数据报；空队列时阻塞等待，发送和释放在锁外执行。
      * 单包异常不终止后续发送；线程退出时关闭接纳并清理剩余引用。
      */
     private void encodedOutRun() {
         try {
             while (true) {
                 PendingDatagram pending;
                 synchronized (encodedSendLock) {
                     // 与入队、关闭共用监视器，循环检查条件以处理虚假唤醒
                     while (encodedQueue.isEmpty() && !encodedSendClosed) {
                         encodedSendLock.wait();
                     }
                     if (encodedSendClosed) return;
                     pending = encodedQueue.removeFirst();
                 }
                 try {
                     try {
                         // 数据已完成编码和加密，发送线程只执行 UDP 发送
                         send(pending.datagram().remoteAddress(), pending.datagram().content());
                     } finally {
                         // 取出后当前线程独占该引用，发送失败也必须释放
                         pending.datagram().content().release();
                     }
                 } catch (Exception e) {
                     log.warn("发送已编码数据报失败，远端地址:{}", pending.datagram().remoteAddress(), e);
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
             PendingDatagram pending;
             while ((pending = encodedQueue.pollFirst()) != null) {
                 try {
                     // 队列只释放尚未移交给消费任务的数据，避免重复释放在途包
                     pending.datagram().content().release();
                 } catch (RuntimeException e) {
                     // 单个缓冲区释放失败不应阻断其余排队数据的清理
                     log.warn("关闭发送队列时释放数据报失败，远端地址:{}", pending.datagram().remoteAddress(), e);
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
