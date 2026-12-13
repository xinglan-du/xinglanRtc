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
 package cn.duxinglan.media.impl.context;


 import cn.duxinglan.media.impl.webrtc.MediaLineInfo;
 import cn.duxinglan.media.impl.protocol.rtp.payload.NegotiatedRtpPayload;
 import cn.duxinglan.media.impl.webrtc.sdp.extmap.Extension;
 import cn.duxinglan.sdp.entity.type.MediaInfoType;
 import org.jspecify.annotations.NonNull;
 import org.jspecify.annotations.Nullable;
 import java.util.Map;

 /** 管理本会话下行媒体行及其已确认的发送参数。 */
 public interface OutboundMediaContext {


     /**
      * 添加发送媒体行信息并返回生成的媒体标识符。
      *
      * @param mediaInfoType 媒体信息类型，指定媒体的类别（如音频或视频）。
      * @param info          媒体行的详细信息，包含与媒体流相关的各类配置及元数据。
      * @return 生成的媒体标识符，用于唯一标识该媒体行。
      */
     @NonNull String addSendMediaLineInfo(MediaInfoType mediaInfoType, MediaLineInfo.Info info);

     /**
      * 为源轨道创建或复用已经停用的下行媒体行。
      * @param mediaInfoType 媒体类型
      * @param info 本轮下行媒体参数
      * @param sourceSessionId 发布会话标识
      * @param sourceMid 发布会话内的轨道 MID
      * @return 本订阅会话的下行 MID
      */
     String addSendMediaLineInfo(MediaInfoType mediaInfoType, MediaLineInfo.Info info,
                                 String sourceSessionId, String sourceMid);

     /**
      * 停用指定版本的下行轨道，保留 SDP 中的媒体行及其位置。
      * @param mid 下行媒体行 MID
      * @param expectedSsrc 被关闭消费者的主媒体流的 SSRC，防止旧关闭任务停用恢复后的轨道
      */
     void stopSendMediaLine(String mid, long expectedSsrc);

     /**
      * 根据媒体标识符获取对应的SDP 媒体行信息。
      *
      * @param mid 媒体标识符，用于唯一标识需要查询的SDP 媒体行。
      *            在媒体协商上下文中，该标识符通常用于区分不同的媒体流。
      * @return 返回对应的SDP 媒体行参数对象 {@link MediaLineInfo}。
      * 如果找不到与指定标识符匹配的SDP 媒体行信息，则返回 null。
      */
     OutboundMediaContext.@Nullable OutboundMediaLineContext getMediaLineContext(String mid);


     boolean isExtMapAllowMixed();


     public interface OutboundMediaLineContext extends MediaLineContext {

         MediaLineInfo.Info getSendInfo();

         /**
          * 根据当前媒体行的协商 ID 和扩展数据约束判断固定编码格式。
          * @return 是否需要固定使用 two-byte 格式
          */
         boolean requiresTwoByteExtensions();

         /**
          * 查询当前媒体行经双方协商确认的混合扩展格式能力。
          * @return 是否允许混用 one-byte 与 two-byte 格式
          */
         boolean isExtMapAllowMixed();

         /**
          * 检查源载荷是否符合已经确认的下行格式；未收到 Answer 时返回 false。
          * @param sourcePayload 源媒体流使用的载荷格式
          * @return 当前下行是否允许转发该格式
          */
         boolean acceptsPayload(NegotiatedRtpPayload sourcePayload);

     }
 }
