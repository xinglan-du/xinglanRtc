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
 package cn.duxinglan.media.impl.protocol.srtp;

 import io.netty.buffer.ByteBuf;
 import lombok.extern.slf4j.Slf4j;

 import javax.crypto.Mac;
 import javax.crypto.spec.SecretKeySpec;
 import java.nio.ByteBuffer;

 /**
  * SrtpUtils 类提供了与 SRTP（Secure Real-time Transport Protocol）协议相关的工具方法。
  * 它主要包含以下功能：
  * <p>
  * 1. 认证标签（Auth Tag）的计算。
  * 2. Payload 类型判断是否属于 SRTP 范围。
  */
 @Slf4j
 public class SrtpUtils {

     public static final int RTP_HEADER_LENGTH = 12;

     /**
      * 判断给定的RTP数据包头部是否包含扩展位。
      * 该方法依据RTP协议规范，检查首字节中的扩展位（X位）是否被置为1。
      *
      * @param data 包含RTP数据包的ByteBuf对象，不能为null，且其可读字节数至少为1
      * @return 如果RTP头部包含扩展位，则返回true；否则返回false
      */
     public static boolean hasHeaderExtension(ByteBuf data) {
         int firstByte = data.getUnsignedByte(0);
         return ((firstByte >> 4) & 0x01) == 1;
     }

     /**
      * 获取RTP报文中CSRC的数量。
      * CSRC数量存储在RTP报文的第一个字节中，使用最低4位表示。
      *
      * @param data 包含RTP报文数据的ByteBuf对象，不能为null，并且其可读字节数至少为1。
      * @return RTP报文中CSRC计数值，一个0到15之间的整数。
      * @throws IllegalArgumentException 如果RTP报文长度不足1字节，抛出该异常。
      */
     public static int getCsrcCount(ByteBuf data) {
         if (data.readableBytes() < 1) {
             throw new IllegalArgumentException("RTP报文长度不足，无法读取CSRC数量");
         }
         int firstByte = data.getUnsignedByte(0);
         return firstByte & 0x0F;
     }

     public static int getSequenceNumber(ByteBuf data) {
         return data.getUnsignedShort(2);
     }

     /**
      * 计算 SRTP Auth Tag（支持 DirectByteBuffer）
      *
      * @param buffer      输入数据（可为堆内或直接内存）
      * @param length      参与认证的数据长度（不包含 auth tag）
      * @param authKey     认证密钥（HMAC-SHA1 密钥）
      * @param roc         Roll-over Counter（4字节，大端序）
      * @param authTagSize 输出 AuthTag 的长度（SRTP 通常为 10）
      * @return 截断后的 Auth Tag
      */
     public static byte[] calculateAuthTag(ByteBuffer buffer, int length,
                                           byte[] authKey, long roc, int authTagSize) {
         try {
             // 初始化 HMAC-SHA1
             Mac mac = Mac.getInstance("HmacSHA1");
             mac.init(new SecretKeySpec(authKey, "HmacSHA1"));

             // 计算数据部分
             int oldLimit = buffer.limit();
             int end = buffer.position() + length;
             if (end < oldLimit) {
                 buffer.limit(end);
             }
             mac.update(buffer); // ✅ 直接支持堆内和直接内存 ByteBuffer
             buffer.limit(oldLimit); // 恢复原 limit
             // 加上 ROC（大端序）
             byte[] rocBytes = new byte[]{
                     (byte) (roc >> 24),
                     (byte) (roc >> 16),
                     (byte) (roc >> 8),
                     (byte) roc
             };
             mac.update(rocBytes);

             // 输出完整 MAC（20 字节）
             byte[] fullTag = mac.doFinal();
             // 截断到指定长度（SRTP 默认 10）
             byte[] truncated = new byte[authTagSize];
             System.arraycopy(fullTag, 0, truncated, 0, authTagSize);
             return truncated;

         } catch (Exception e) {
             throw new RuntimeException("计算 SRTP AuthTag 失败", e);
         }
     }

     /**
      * 判断指定的 Payload Type 是否属于 SRTP（Secure Real-time Transport Protocol）的范围。
      *
      * @param payloadType 一个整数，表示 RTP 数据包的 Payload Type。
      * @return 如果该 Payload Type 属于 SRTP 范围，则返回 true；否则返回 false。
      */
     public static boolean isSrtp(int payloadType) {
         return payloadType < 200 || payloadType > 207;
     }


     public static long getRtpSsrc(ByteBuf data) {
         return data.getUnsignedInt(8);
     }


     public static int getHeaderLength(ByteBuf data) {
         //默认是12字节的头长度
         int headerLength = SrtpUtils.RTP_HEADER_LENGTH;
         int csrcCount = getCsrcCount(data);
         //如果csrcCount大于0，说明有CSRC字段，需要加上4个字节的长度
         headerLength += csrcCount * 4;
         if (hasHeaderExtension(data)) {
             //如果存在头部扩展，需要加上扩展头的长度
             //读取当前的扩展头 扩展头为4字节 其中后2个字节是长度 直接读取即可
             int extensionLength = data.getUnsignedShort(headerLength + 2);
             headerLength += 4 + (extensionLength * 4);
         }
         return headerLength;
     }
 }
