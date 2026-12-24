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
 package cn.duxinglan.media.impl.webrtc.sdp.extmap;


 import cn.duxinglan.sdp.entity.type.MediaInfoType;
 import lombok.Getter;
 import java.util.Optional;

 /** 服务端支持的 RTP 头扩展及其稳定 URI。 */
 public enum ExtensionType {

     /** RFC 6464 音频电平扩展。 */
     AUDIO_LEVEL(MediaInfoType.AUDIO, "urn:ietf:params:rtp-hdrext:ssrc-audio-level"),

     /** 3GPP TS 26.114 视频方向扩展（CVO）。 */
     VIDEO_ORIENTATION(MediaInfoType.VIDEO, "urn:3gpp:video-orientation"),

     /** BUNDLE 内用于关联 SDP 媒体行的 MID，适用于音频和视频。 */
     MID(null, "urn:ietf:params:rtp-hdrext:sdes:mid"),

     /**
      * 表示传输时间偏移的 RTP 头扩展类型。
      * <ul>
      *   <li>此扩展类型适用于视频流（MediaInfoType.VIDEO）。</li>
      *   <li>对应的 URI 标识符为 "urn:ietf:params:rtp-hdrext:toffset"。</li>
      * </ul>
      * 该扩展用于在 RTP 数据包头中附加传输时间的偏移信息，
      * 使接收方能够更准确地计算流的传输延迟。
      */
     TRANSMISSION_TIME_OFFSET_EXTENSION(MediaInfoType.VIDEO, "urn:ietf:params:rtp-hdrext:toffset"),
     /** 音视频共用的 WebRTC 绝对发送时间扩展。 */
     ABS_SEND_TIME(null, "http://www.webrtc.org/experiments/rtp-hdrext/abs-send-time");


     @Getter
     /** 扩展适用的媒体类型；为空表示音频和视频共用。 */
     private final MediaInfoType infoType;

     @Getter
     private final String value;

     private ExtensionType(MediaInfoType infoType, String value) {
         this.infoType = infoType;
         this.value = value;
     }


     /**
      * 判断扩展是否适用于指定媒体类型。
      * @param mediaInfoType 媒体行类型
      * @return 通用扩展或媒体类型匹配时为 true
      */
     public boolean supportsMediaType(MediaInfoType mediaInfoType) {
         return infoType == null || infoType == mediaInfoType;
     }

     public static Optional<ExtensionType> forValue(String value) {
         for (ExtensionType extensionType : values()) {
             if (extensionType.value.equals(value)) {
                 return Optional.of(extensionType);
             }
         }
         return Optional.empty();
     }


 }
