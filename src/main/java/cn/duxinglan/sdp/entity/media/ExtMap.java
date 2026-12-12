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
 package cn.duxinglan.sdp.entity.media;


import cn.duxinglan.sdp.entity.type.MediaDirectionType;
import org.jspecify.annotations.Nullable;

 /**
  * RFC 8285 扩展映射，方向以此 SDP 的发送方为参照。
  * @param key 扩展 ID，范围为 1 至 255
  * @param value 扩展 URI
  * @param direction 显式扩展方向，省略时为空
  * @param attributes URI 后的扩展参数，未指定时为空字符串
  */
 public record ExtMap(Integer key, String value, @Nullable MediaDirectionType direction, String attributes) {
     /**
      * 创建未限定方向、无附加参数的兼容映射。
      * @param key 扩展 ID
      * @param value 扩展 URI
      */
     public ExtMap(Integer key, String value) {
         this(key, value, null, "");
     }

     /**
      * 判断 SDP 发送方是否允许发送该扩展。
      * @param mediaDirection 所属媒体行声明的方向，可为空
      * @return 扩展有效方向是否允许发送
      */
     public boolean allowsSending(@Nullable MediaDirection mediaDirection) {
         MediaDirectionType effectiveDirection = resolveDirection(mediaDirection);
         return effectiveDirection == MediaDirectionType.SENDRECV || effectiveDirection == MediaDirectionType.SENDONLY;
     }

     /**
      * 判断 SDP 发送方是否允许接收该扩展。
      * @param mediaDirection 所属媒体行声明的方向，可为空
      * @return 扩展有效方向是否允许接收
      */
     public boolean allowsReceiving(@Nullable MediaDirection mediaDirection) {
         MediaDirectionType effectiveDirection = resolveDirection(mediaDirection);
         return effectiveDirection == MediaDirectionType.SENDRECV || effectiveDirection == MediaDirectionType.RECVONLY;
     }

     /**
      * 按 RFC 8285 第 7 节解析扩展方向。
      * @param mediaDirection 所属媒体行声明的方向，可为空
      * @return 显式方向、继承的媒体行方向或协议规定的默认方向
      */
     private MediaDirectionType resolveDirection(@Nullable MediaDirection mediaDirection) {
         if (direction != null) {
             return direction;
         }
         // 未声明方向或媒体行处于 inactive 时，扩展方向默认为 sendrecv。
         if (mediaDirection == null || mediaDirection.type() == MediaDirectionType.INACTIVE) {
             return MediaDirectionType.SENDRECV;
         }
         return mediaDirection.type();
     }
 }
