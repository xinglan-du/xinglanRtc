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

 import java.util.List;

 /**
  * 提供 RTP Header Extension 的结构化编码与长度计算能力。
  */
 public class RtpExtensionUtils {

     /**
      * 禁止创建工具类实例。
      */
     private RtpExtensionUtils() {
     }

     /**
      * 将扩展元素编码为 RFC 8285 扩展数据，并补齐到 32 位字边界。
      *
      * @param extension 待编码的扩展块
      * @return 不包含 4 字节扩展头的编码结果
      * @throws IllegalArgumentException 扩展元素无法使用指定 profile 编码时抛出
      */
     public static byte[] encodeData(RtpExtension extension) {
         List<ExtensionElement> elements = extension.getExtensionElements();
         int dataLength = calculateDataLength(extension.getProfileType(), elements);
         // RFC 8285 扩展数据必须补齐到 32 位字边界
         int paddedLength = (dataLength + 3) & ~0x03;
         byte[] encoded = new byte[paddedLength];
         int offset = 0;

         for (ExtensionElement element : elements) {
             byte[] data = element.getData();
             if (extension.getProfileType() == ExtensionElementType.ONE_BYTE) {
                 validateOneByteElement(element, data);
                 encoded[offset++] = (byte) ((element.getId() << 4) | (data.length - 1));
             } else {
                 validateTwoByteElement(element, data);
                 encoded[offset++] = (byte) element.getId();
                 encoded[offset++] = (byte) data.length;
             }
             System.arraycopy(data, 0, encoded, offset, data.length);
             offset += data.length;
         }
         return encoded;
     }

     /**
      * 计算扩展数据编码后的 32 位字数量。
      *
      * @param extension 待计算的扩展块
      * @return 扩展数据占用的 32 位字数量
      */
     public static int calculateLengthInWords(RtpExtension extension) {
         int dataLength = calculateDataLength(extension.getProfileType(), extension.getExtensionElements());
         return (dataLength + 3) / 4;
     }

     /**
      * 根据扩展元素的 ID 和数据长度选择最紧凑的 RFC 8285 profile。
      *
      * @param elements 待发送的扩展元素
      * @return one-byte 元素均可表示时返回 {@code 0xBEDE}，否则返回 two-byte profile {@code 0x1000}
      */
     public static int selectProfile(List<ExtensionElement> elements) {
         for (ExtensionElement element : elements) {
             int dataLength = element.getData().length;
             if (element.getId() < 1 || element.getId() > 14 || dataLength < 1 || dataLength > 16) {
                 return 0x1000;
             }
         }
         return 0xBEDE;
     }

     /**
      * 计算未补齐前的扩展元素编码长度。
      *
      * @param elementType 扩展元素编码格式
      * @param elements    扩展元素列表
      * @return 未补齐的字节数
      */
     private static int calculateDataLength(ExtensionElementType elementType, List<ExtensionElement> elements) {
         //如果使用的是openByte则head是1字节，否则是2字节
         int headerLength = elementType == ExtensionElementType.ONE_BYTE ? 1 : 2;
         int dataLength = 0;
         for (ExtensionElement element : elements) {
             dataLength += headerLength + element.getData().length;
         }
         return dataLength;
     }

     /**
      * 校验 one-byte 扩展元素的 ID 和长度范围。
      *
      * @param element 待校验元素
      * @param data    元素数据
      */
     private static void validateOneByteElement(ExtensionElement element, byte[] data) {
         if (element.getId() < 1 || element.getId() > 14 || data.length < 1 || data.length > 16) {
             throw new IllegalArgumentException("不符合RFC8285单字节扩展");
         }
     }

     /**
      * 校验 two-byte 扩展元素的 ID 和长度范围。
      *
      * @param element 待校验元素
      * @param data    元素数据
      */
     private static void validateTwoByteElement(ExtensionElement element, byte[] data) {
         if (element.getId() < 1 || element.getId() > 255 || data.length > 255) {
             throw new IllegalArgumentException("不符合RFC8285双字节扩展");
         }
     }

 }
