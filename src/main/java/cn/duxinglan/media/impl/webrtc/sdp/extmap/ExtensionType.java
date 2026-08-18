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

 public enum ExtensionType {

     TRANSMISSION_TIME_OFFSET_EXTENSION(MediaInfoType.VIDEO, "urn:ietf:params:rtp-hdrext:toffset"),
     ;


     @Getter
     private final MediaInfoType infoType;

     @Getter
     private final String value;

     private ExtensionType(MediaInfoType infoType, String value) {
         this.infoType = infoType;
         this.value = value;
     }


     public static ExtensionType forValue(String value) {
         for (ExtensionType extensionType : values()) {
             if (extensionType.value.equals(value)) {
                 return extensionType;
             }
         }
         return null;
     }


 }
