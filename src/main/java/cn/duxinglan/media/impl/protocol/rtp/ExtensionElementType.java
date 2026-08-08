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
 package cn.duxinglan.media.impl.protocol.rtp;

/**
 * RFC 8285 定义的 RTP Header Extension 元素编码格式。
 */
 public enum ExtensionElementType {

     ONE_BYTE,
     TWO_BYTE,
     ;


     /**
      * 根据 16 位扩展 profile 判断元素编码格式。
      *
      * @param profile RTP Header Extension 的 16 位无符号 profile
      * @return profile 对应的元素编码格式
      * @throws IllegalArgumentException profile 不是 RFC 8285 定义的元素编码格式时抛出
      */
     public static ExtensionElementType fromProfile(int profile) {
         if (profile == 0xBEDE) {
             return ONE_BYTE;
         } else if ((profile & 0xFFF0) == 0x1000) {
             return TWO_BYTE;
         } else {
             throw new IllegalArgumentException("Invalid byte value for ExtensionElementType: " + profile);
         }
     }


     public Integer getProfile() {
         return switch (this) {
             case ONE_BYTE -> 0xBEDE;
             case TWO_BYTE -> 0x1000;
             default -> throw new IllegalArgumentException("Invalid ExtensionElementType: " + this);
         };
     }
 }
