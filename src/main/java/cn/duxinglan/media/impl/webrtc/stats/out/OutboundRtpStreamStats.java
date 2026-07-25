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
 package cn.duxinglan.media.impl.webrtc.stats.out;


 import cn.duxinglan.media.impl.webrtc.rtcp.SenderReportSnapshot;
 import cn.duxinglan.media.impl.protocol.rtp.RtpPacket;
 import cn.duxinglan.sdp.entity.rtp.RtpPayload;
 import lombok.Data;
 import lombok.extern.slf4j.Slf4j;

 import java.util.Map;

 /**
  * 表示一个用于追踪和统计外部 RTP 数据流的统计信息的类。
  * 该类的主要功能是维护 RTP 数据包的流媒体计数、时间戳以及 NTP 时间锚点信息，
  * 并生成对应的 Sender Report 快照。
  * <p>
  * 主要适用场景：
  * - 用于 RTP 会话期间统计 RTP 数据包的发送数量和字节数。
  * - 提供基于 NTP 和 RTP 时间的时间戳之间的关系，用于同步和调试。
  * - 提供 Sender Report 数据生成，方便统计汇报和分析。
  * <p>
  * 功能特点：
  * - 追踪 RTP 时间戳和流量统计，如数据包计数和字节数统计。
  * - 支持动态调整媒体 clockRate。
  * - 提供基于 NTP 时间戳的 Sender Report 快照以满足 RTCP 报告需求。
  * <p>
  * 核心字段：
  * - ssrc：唯一标识 RTP 数据流的同步源标识符。
  * - packetCount：累计发送的 RTP 数据包数量。
  * - octetCount：累计发送的 RTP 数据包字节数。
  * - rtpTimestamp：最新的 RTP 时间戳，用于计算时间相关的统计。
  * - clockRate：当前媒体的时钟速率，用于时间戳转换（如 90000 或 48000）。
  * <p>
  * 核心方法：
  * - onRtpPacket：接受一个 RTP 数据包并更新统计计数及时间戳。
  * - ntpNow64：计算当前时间的 NTP 时间戳（RFC 标准）。
  * - generatedSenderReportSnapshot：生成一个包含重要信息的 Sender Report 快照。
  * <p>
  * 注意事项：
  * - clockRate 值的正确性直接影响时间计算的准确性，应在接收到有效负载时更新。
  * - 在首次调用 onRtpPacket 时会初始化与 RTP 时间戳相关的 NTP 时间锚点。
  * - RtpPayload 映射表需要在创建对象时正确传入以支持动态负载类型。
  */
 @Slf4j
 @Data
 public class OutboundRtpStreamStats {

     /**
      * 表示 RTP 数据流的同步源标识符 (SSRC)。
      * SSRC 是 RTP 协议中的一个关键字段，用于唯一标识一个 RTP 数据流的来源。
      * 接收端可以通过该字段区分来自不同发送源的 RTP 数据包。
      * <p>
      * 特性：
      * - SSRC 应该在同一 RTP 会话中是唯一的。
      * - 如果发生 SSRC 冲突，发送端应重新生成一个新的唯一标识符以避免冲突。
      * <p>
      * 使用场景：
      * - 在 RTP 会话中，SSRC 用于区分多个流媒体来源。
      * - 在统计信息收集和 RTCP（实时传输控制协议）报告中，SSRC 用作流的唯一标识符，以跟踪和报告数据包的相关信息。
      */
     private final long ssrc;

     /**
      * 表示 RTP 负载类型的映射关系，用于存储负载类型 (Payload Type) 与其相关联的
      * {@link RtpPayload} 实例之间的映射。
      * <p>
      * 该变量的用途包括：
      * 1. 根据接收到的 RTP 数据包的负载类型，快速检索对应的负载信息，如编码类型、时钟速率等。
      * 2. 在媒体协商过程中，建立媒体流的负载类型与编码格式之间的匹配关系。
      * 3. 提供与 RTP 数据包解析和处理相关的上下文信息。
      * <p>
      * 键 (Key) 表示负载类型，通常值域为 0 到 127，根据 RTP 标准协议定义。
      * 值 (Value) 是 {@link RtpPayload} 实例，表示负载类型对应的详细描述信息。
      * <p>
      * 该映射是不可变的 (final)，初始化后的内容不会被修改。
      */
     private final Map<Integer, RtpPayload> rtpPayloads;

     /**
      * 表示已发送的 RTP 数据包总数。
      * <p>
      * packetCount 是一个累计计数器，用于记录通过此 RTP 流发送的 RTP 数据包的总数。
      * 每次调用发送 RTP 数据包的相关方法时，该计数器会递增。
      * <p>
      * 应用场景：
      * 1. 用于生成统计数据，例如监控 RTP 会话的发送质量。
      * 2. 与 NTP 时间戳的关联用于生成 Sender Report，以便接收端进行同步或网络状况评估。
      * 3. 在报表和数据分析中，汇总发送的总数据包数量。
      * <p>
      * 注意事项：
      * - 该计数器主要与 RTP 会话绑定，不能跨会话使用。
      * - 计数器以 long 类型存储，能够支持较大范围的数据包计数。
      */
     private long packetCount;

     /**
      * 表示通过 RTP 数据流发送的媒体数据的累计字节数。
      * <p>
      * 该字段用于统计从开始传输至当前累计发送的有效载荷数据大小（以字节为单位），
      * 不包括 RTP 数据包头部及其他附加部分，仅针对实际的媒体数据内容。
      * <p>
      * 应用场景包括：
      * 1. 网络统计：用于计算带宽使用率、监控数据发送情况。
      * 2. 性能评估：在生成发送方报告（Sender Report）时，作为流量统计的重要参数。
      * 3. 故障排查：结合其他字段（如包计数）用于分析数据损耗或传输效率。
      */
     private long octetCount;

     /**
      * 表示当前最新的 RTP 时间戳。
      * <p>
      * rtpTimestamp 是一个基于 RTP (实时传输协议) 的时间戳，用于标识媒体流中的数据帧时间。
      * 此字段的值是最近接收或发送的 RTP 数据包的时间戳。
      * <p>
      * 主要作用：
      * 1. 在 RTP 媒体流中，用于标识媒体帧的时间顺序。
      * 2. 配合时钟速率 (clock rate) 和 NTP 时间 (Network Time Protocol) 进行时间同步。
      * 3. 用于生成 RTCP 发送报告 (Sender Report)，协助接收端的播放统计和同步。
      * <p>
      * 注意事项：
      * - 时间戳的值和时钟速率密切相关，例如视频的通常为 90000Hz，音频 (如 OPUS) 为 48000Hz。
      * - 此字段的递增模式与 RTP 协议中定义的负载格式相关，如音视频编码格式。
      * - 协议中高效的时间戳设计使系统在处理媒体流时具备良好的同步和解码性能。
      */
     // 当前最新 RTP timestamp
     private long rtpTimestamp;

     /**
      * 用于存储基于 NTP (Network Time Protocol, 网络时间协议) 的 64 位时间戳。
      * <p>
      * baseNtp64 是一个长整型变量，遵循 NTP 时间格式：
      * - 高 32 位表示自 1900 年 1 月 1 日以来的秒数。
      * - 低 32 位表示当前秒内的小数部分，以 2^-32 秒为单位。
      * <p>
      * 主要用途包括：
      * 1. 作为时间锚点，与 RTP 时间戳进行映射，从而支持时间同步和流媒体的播放调度。
      * 2. 在发送方和接收方之间进行时间对齐，用于生成或解析 RTCP 的 Sender Report。
      * 3. 用于计算和分析音视频流中的延时和抖动。
      */
     // ===== SR 时间锚点 =====
     private long baseNtp64;

     /**
      * 用于存储基础 RTP 时间戳 (RTP Timestamp) 值。
      * <p>
      * baseRtpTimestamp 表示 RTP 流的基准时间戳，通常用于计算相对时间或同步流媒体数据。
      * 该值通常在初始化 RTP 会话时设置，并在后续计算过程中用于生成或对齐 RTP 时间戳。
      * 应用场景包括但不限于：
      * 1. RTP 流的时间戳偏移计算。
      * 2. 发送端和接收端时钟同步。
      * 3. 在生成发送报告 (Sender Report) 时用作参考时间。
      */
     private long baseRtpTimestamp;

     /**
      * 表示当前媒体的时钟速率 (clock rate)。
      * <p>
      * clockRate 定义了 RTP 数据包的时间刻度单位（单位：Hz），
      * 用于解释 RTP 时间戳的含义，确保接收和解码数据时的同步。
      * 该值通常依据媒体类型和编码格式动态设置。
      * <p>
      * 典型值包括：
      * - 音频媒体：通常为 48000 Hz（例如 OPUS 编码）
      * - 视频媒体：通常为 90000 Hz（例如 H264 或 VP8 编码）
      * <p>
      * 应用场景：
      * 1. 在 RTP 流的时间戳计算中，用于将时间戳值映射到实际时间。
      * 2. 在流媒体协议协商期间，用于指定媒体的时间基准以确保传输的正确性。
      * 3. 在解码音视频数据时，提供帧与帧之间的时间间隔参考。
      * <p>
      * 注意：初始值为 -1，表示未初始化的状态。
      */
     // 当前媒体 clockRate（关键）
     private int clockRate = -1;

     public OutboundRtpStreamStats(long ssrc, Map<Integer, RtpPayload> rtpPayloads) {
         this.ssrc = ssrc;
         this.rtpPayloads = rtpPayloads;
     }

     /**
      * RTP 发送时调用
      */
     public void onRtpPacket(RtpPacket rtpPacket) {

         // 获取 payload 对应 clockRate
         RtpPayload payload = rtpPayloads.get(rtpPacket.getPayloadType());
         if (payload != null) {
             this.clockRate = payload.getClockRate();
         }

         // 初始化 SR 时间锚点
         if (packetCount == 0) {
             baseNtp64 = ntpNow64();
             baseRtpTimestamp = rtpPacket.getTimestamp();
         }

         this.rtpTimestamp = rtpPacket.getTimestamp();

         packetCount++;
         octetCount += rtpPacket.getPayload().readableBytes();
     }


     /**
      * NTP 时间（RFC标准）
      */
     private long ntpNow64() {

         long nowMs = System.currentTimeMillis();

         long sec = (nowMs / 1000) + 2208988800L;
         long ms = nowMs % 1000;

         long frac = (ms * 0x100000000L) / 1000;

         return (sec << 32) | (frac & 0xFFFFFFFFL);
     }

     public SenderReportSnapshot generatedSenderReportSnapshot() {
         long ntp64 = ntpNow64();
//         log.info("转换后的时间：{}", instant);
         return new SenderReportSnapshot(
                 ntp64,
                 rtpTimestamp,
                 packetCount,
                 octetCount
         );

     }

 }
