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
 import cn.duxinglan.sdp.entity.rtp.RtpPayload;
 import cn.duxinglan.media.impl.webrtc.sdp.extmap.Extension;
 import cn.duxinglan.sdp.entity.type.MediaInfoType;
 import org.jspecify.annotations.NonNull;
 import org.jspecify.annotations.Nullable;

 import java.util.Map;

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
      * 根据媒体标识符获取对应的媒体线路信息。
      *
      * @param mid 媒体标识符，用于唯一标识需要查询的媒体线路。
      *            在媒体协商上下文中，该标识符通常用于区分不同的媒体流。
      * @return 返回对应的媒体线路信息对象 {@link MediaLineInfo}。
      * 如果找不到与指定标识符匹配的媒体线路信息，则返回 null。
      */
     OutboundMediaContext.@Nullable OutboundMediaLineContext getMediaLineContext(String mid);


     boolean isExtMapAllowMixed();


     public interface OutboundMediaLineContext extends MediaLineContext {

         MediaLineInfo.Info getSendInfo();

         /**
          * 检查源载荷是否符合已经确认的下行格式；未收到 Answer 时返回 false。
          * @param sourcePayload 源流使用的载荷格式
          * @return 当前下行是否允许转发该格式
          */
         boolean acceptsPayload(RtpPayload sourcePayload);

     }
 }
