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
 import lombok.Data;

 /**
  * 表示入站的数据包模型，封装了网络通信中接收到的数据包相关信息。
  * <p>
  * 此类主要用于描述网络通道中传输的入站数据包，包括其到达时间、数据内容等。
  * 在多线程数据接收场景下，它可以作为数据包的抽象封装对象，为上层业务逻辑提供统一的处理入口。
  * <p>
  * 注意：
  * - 该类为不可变类（immutable），设计为线程安全。
  * - 数据包完成处理后，需调用 {@code release} 方法释放底层缓冲区资源。
  */
 @Data
 public class InboundPacket {

     /**
      * 表示与特定网络通道关联的上下文信息。
      * <p>
      * 此字段用于维护当前数据包处理所需的通道上下文环境。
      * 它提供了例如分配缓冲区、发送数据包及获取远程地址等功能。
      * <p>
      * 设计此字段的目的是支持网络通信的抽象操作，例如数据包的传输和处理，
      * 并将网络底层细节封装在通道上下文接口中，以提高代码的可扩展性和可维护性。
      * <p>
      * 该字段为不可变（final），确保在对象生命周期内的线程安全性和一致性。
      */
     private final ChannelContext channelContext;
     /**
      * 表示数据包到达的时间戳，单位为纳秒。
      * <p>
      * 该字段记录了数据包被接收的时间，通常使用高精度计时器（如 {@link System#nanoTime()}）获取。
      * 此时间戳主要用于分析数据包之间的时序关系、延迟测量和其他时间相关的统计。
      * <p>
      * 注意：
      * - 该时间戳是相对值，而非绝对的标准时间。
      * - 不同系统的时间戳起点可能不同，因此不可直接用于跨设备同步。
      */
     private final long arrivalTimeNs;
     /**
      * 表示接收到的原始数据包内容。
      * <p>
      * 该字段存储了网络通信中接收到的数据包的实际字节信息，以 {@link ByteBuf} 形式表现。
      * 数据包通常是通过网络传输的内容，例如 RTP 或 RTCP 数据包的封装。
      * <p>
      * 设计此字段的目的是提供高效的、可变长度的缓冲区以处理数据包，
      * 并尽量避免频繁的内存分配和复制操作。
      * <p>
      * 注意：
      * - 此字段是只读的（final），保证其线程安全性及数据一致性。
      * - 使用该字段的任何对象需要在适当阶段完成资源释放（如归还缓冲区），
      * 以避免内存泄漏。
      */
     private final ByteBuf packet;
     /**
      * 表示数据包的长度，单位为字节。
      * <p>
      * 该字段用于存储接收到的数据包的字节总数。
      * 它通过 {@link ByteBuf#readableBytes()} 方法计算得到，表示该数据包的有效负载长度。
      * <p>
      * 注意：
      * - 该字段为只读（final），确保其在对象生命周期内的一致性和线程安全性。
      * - 该字段的值是基于数据包内容动态确定的，通常用于数据包解析或校验时的长度验证。
      */
     private final int packetLength;

     public InboundPacket(ChannelContext channelContext, long arrivalTimeNs, ByteBuf packet) {
         this.channelContext = channelContext;
         this.arrivalTimeNs = arrivalTimeNs;
         this.packet = packet;
         this.packetLength = packet.readableBytes();
     }

     public void release() {
         packet.release();
     }
 }
