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

 import cn.duxinglan.media.impl.protocol.srtp.SrtpUtils;
 import io.netty.buffer.ByteBuf;
 import io.netty.buffer.Unpooled;
 import lombok.Getter;
 import lombok.Setter;
 import lombok.extern.slf4j.Slf4j;

 import javax.crypto.*;
 import javax.crypto.spec.IvParameterSpec;
 import javax.crypto.spec.SecretKeySpec;
 import java.nio.ByteBuffer;
 import java.security.*;

 /**
  * SRtpContext 类是 Secure Real-time Transport Protocol (SRTP) 上下文的核心实现。
  * 它提供了 SRTP 数据加密与认证的功能，包括密钥派生、加密负载处理以及包序列号相关的处理逻辑。
  * 该类广泛用于实时音视频传输中的保护数据安全。
  * <p>
  * 构造函数:
  * - 提供了上下文初始化所需的主要参数，包括 SSRC、密钥派生函数和操作模式。
  * <p>
  * 功能:
  * - 支持 SRTP 数据包负载的加密处理。
  * - 按照 SRTP 规范生成基于序列号的初始化向量 (IV)。
  * - 根据包序列号推测循环滚动计数器 (ROC) 的当前值。
  * <p>
  * 每个实例只能用于单个 SSRC 和单一收发方向。由于密码学实例和序列状态均不是线程安全的，
  * 调用方必须在同一 Netty EventLoop 或其他单线程上使用本上下文。
  */
 @Slf4j
 public class SRtpContext {


     /**
      * 当前上下文绑定的 32 位无符号 SSRC。
      */
     private final long ssrc;

     /**
      * 已成功处理的最高 16 位无符号 RTP 序列号，{@code -1} 表示尚未处理数据包。
      */
     @Setter
     private int lastSeq = -1;

     /**
      * 与 {@link #lastSeq} 配套的已确认滚动计数器。
      */
     private int roc = 0;

     private final Cipher cipher;

     private final int opmode;

     private final SecretKeySpec spec;

     @Getter
     private final SrtpKeyDerivationFunction kdf;

     private final Mac mac;

     @Getter
     private final int authTagLength;


     public SRtpContext(long ssrc, SrtpKeyDerivationFunction kdf, int opmode, int authTagLength) throws NoSuchPaddingException, NoSuchAlgorithmException, InvalidKeyException {
         this.ssrc = ssrc;
         this.opmode = opmode;
         this.kdf = kdf;
         this.authTagLength = authTagLength;
         kdf.calculationSaltKey(SrtpKeyDerivationFunction.LABEL_RTP_SALT);
         kdf.calculationAuthKey(SrtpKeyDerivationFunction.LABEL_RTP_MSG_AUTH);
         kdf.calculationEncKey(SrtpKeyDerivationFunction.LABEL_RTP_ENCRYPTION);
         this.spec = new SecretKeySpec(kdf.getEncKey(), "AES");
         Provider provider = Security.getProvider("SunJCE");
         cipher = Cipher.getInstance("AES/CTR/NoPadding", provider);
         mac = Mac.getInstance("HmacSHA1");
         mac.init(new SecretKeySpec(kdf.getAuthKey(), "HmacSHA1"));
     }


     /**
      * 使用本包推测的 ROC 计算并处理加密负载。
      *
      * @param inputBuffer    输入数据缓冲区
      * @param outputBuffer   输出数据缓冲区
      * @param sequenceNumber RTP 的 16 位无符号序列号
      * @param packetRoc      本包应使用的 ROC
      * @return 已写入输出缓冲区的字节数
      * @throws InvalidAlgorithmParameterException 如果加密算法参数无效
      * @throws InvalidKeyException                如果加密密钥无效
      * @throws ShortBufferException               如果输出缓冲区容量不足
      * @throws IllegalBlockSizeException          如果输入数据块大小无效
      * @throws BadPaddingException                如果填充数据无效
      */
     private int calculationPayload(ByteBuffer inputBuffer, ByteBuffer outputBuffer, int sequenceNumber, int packetRoc) throws InvalidAlgorithmParameterException, InvalidKeyException, ShortBufferException, IllegalBlockSizeException, BadPaddingException {
         byte[] iv = calculationIV(sequenceNumber, packetRoc, kdf.getSaltKey());
         cipher.init(this.opmode, this.spec, new IvParameterSpec(iv));
         return cipher.doFinal(inputBuffer, outputBuffer);
     }


     /**
      * 根据序列号和盐值密钥计算初始化向量 (IV)。
      *
      * @param sequenceNumber 数据包的序列号，用于生成初始化向量的一部分。
      * @param packetRoc      本包推测的滚动计数器。
      * @param saltKey        盐值密钥，用于混淆生成的初始化向量。
      * @return 计算得到的初始化向量 (IV)。
      */
     private byte[] calculationIV(int sequenceNumber, int packetRoc, byte[] saltKey) {
         // SRTP 包索引由 32 位 ROC 和 16 位无符号序列号组成
         long index = (Integer.toUnsignedLong(packetRoc) << 16)
                 | Integer.toUnsignedLong(sequenceNumber);
         byte[] iv = new byte[16];
         // byte[] iv = new byte[16];
         iv[0] = saltKey[0];
         iv[1] = saltKey[1];
         iv[2] = saltKey[2];
         iv[3] = saltKey[3];
         int i;
         for (i = 4; i < 8; i++) {
             iv[i] = (byte) ((0xFF & (ssrc >> ((7 - i) * 8))) ^ saltKey[i]);
         }
         for (i = 8; i < 14; i++) {
             iv[i] = (byte) ((0xFF & (byte) (index >> ((13 - i) * 8))) ^ saltKey[i]);
         }
         iv[14] = iv[15] = 0;
         return iv;
     }


     /**
      * 根据当前已确认状态推测此包的 ROC。
      * <p>
      * 该方法不会修改上下文状态，避免未通过认证的数据包推进 ROC。
      *
      * @param seq 本包的 16-bit 序列号（0..65535）
      * @return packetRoc 该包应使用的 ROC
      */
     public int guessPacketRoc(int seq) {
         return estimatePacketIndex(seq).packetRoc();
     }

     /**
      * 根据 RFC 3711 附录 A 的半序列号空间规则推测本包索引。
      *
      * @param sequenceNumber RTP 的 16 位无符号序列号
      * @return 不修改已确认状态的包索引推测结果
      */
     private PacketIndexEstimate estimatePacketIndex(int sequenceNumber) {
         if (lastSeq == -1) {
             long packetIndex = (Integer.toUnsignedLong(roc) << 16)
                     | Integer.toUnsignedLong(sequenceNumber);
             return new PacketIndexEstimate(roc, packetIndex, true);
         }

         int packetRoc = roc;
         boolean advancesState;
         if (lastSeq < 32768) {
             if (sequenceNumber - lastSeq > 32768) {
                 // 高序列号包在回绕后到达，它属于前一个 ROC
                 packetRoc = Math.max(0, roc - 1);
                 advancesState = false;
             } else {
                 advancesState = sequenceNumber > lastSeq;
             }
         } else if (lastSeq - 32768 > sequenceNumber) {
             // 当前已确认序列号位于高半区，小序列号包表示发生回绕
             packetRoc = roc + 1;
             advancesState = true;
         } else {
             advancesState = sequenceNumber > lastSeq;
         }

         long packetIndex = (Integer.toUnsignedLong(packetRoc) << 16)
                 | Integer.toUnsignedLong(sequenceNumber);
         return new PacketIndexEstimate(packetRoc, packetIndex, advancesState);
     }

     /**
      * 在数据包完整处理成功后提交已确认序列状态。
      *
      * @param sequenceNumber 已成功处理的 RTP 序列号
      * @param estimate       处理本包时使用的包索引推测结果
      */
     private void commitPacketIndex(int sequenceNumber, PacketIndexEstimate estimate) {
         if (!estimate.advancesState()) {
             return;
         }
         roc = estimate.packetRoc();
         lastSeq = sequenceNumber;
     }

     private boolean contrastAuthTag(ByteBuf data, int packetRoc) {
         int length = data.readableBytes() - authTagLength;
         byte[] expectedAuthTag = SrtpUtils.calculateAuthTag(
                 data.nioBuffer(),
                 length,
                 getKdf().getAuthKey(),
                 packetRoc,
                 authTagLength
         );
         byte[] actualAuthTag = getAuthTag(data);
         return MessageDigest.isEqual(actualAuthTag, expectedAuthTag);
     }


     private byte[] getAuthTag(ByteBuf data) {
         byte[] authTag = new byte[authTagLength];
         data.getBytes(data.readableBytes() - authTagLength, authTag);
         return authTag;
     }

     /**
      * 解密给定的 SRTP 数据包。
      *
      * @param data 要解密的输入数据缓冲区，包含加密的 SRTP 数据包。
      * @return 解密后的数据缓冲区，包含有效负载数据和解密后的内容。
      * @throws InvalidAlgorithmParameterException 如果加密算法的参数无效。
      * @throws ShortBufferException               如果输出缓冲区容量不足以存储解密后的数据。
      * @throws IllegalBlockSizeException          如果块大小非法（当使用分组加密时）。
      * @throws BadPaddingException                如果填充机制检测到错误的数据。
      * @throws InvalidKeyException                如果使用的密钥无效。
      */
     public ByteBuf decrypt(ByteBuf data) throws InvalidAlgorithmParameterException, ShortBufferException, IllegalBlockSizeException, BadPaddingException, InvalidKeyException {
         int sequenceNumber = SrtpUtils.getSequenceNumber(data);
         PacketIndexEstimate estimate = estimatePacketIndex(sequenceNumber);
         if (!contrastAuthTag(data, estimate.packetRoc())) {
             log.warn("SRTP 认证失败，ssrc={}, sequenceNumber={}, packetRoc={}", ssrc, sequenceNumber, estimate.packetRoc());
             return null;
         }

         // 认证成功后仍使用同一个推测 ROC 解密，避免 IV 与认证输入对应不同的包索引
         int decryptLength = data.readableBytes() - this.authTagLength;
         ByteBuf decryptByteBuf = Unpooled.buffer(decryptLength);
         int headerLength = SrtpUtils.getHeaderLength(data);
         decryptByteBuf.writeBytes(data, 0, headerLength);
         int payloadLength = decryptLength - headerLength;
         int processedLength = calculationPayload(data.nioBuffer(headerLength, payloadLength), decryptByteBuf.nioBuffer(headerLength, payloadLength), sequenceNumber, estimate.packetRoc());
         decryptByteBuf.writerIndex(decryptByteBuf.writerIndex() + processedLength);

         // 只有认证和解密均成功时才推进已确认状态
         commitPacketIndex(sequenceNumber, estimate);
         return decryptByteBuf;
     }

     /**
      * 加密 RTP 数据包的负载，并在包尾追加认证标签。
      *
      * @param decryptByteBuf 包含明文 RTP 数据包的输入缓冲区，不推进其读索引
      * @param encryptBytebuf 接收 SRTP 数据包的输出缓冲区
      * @throws InvalidAlgorithmParameterException 如果加密算法参数无效
      * @throws ShortBufferException               如果输出缓冲区容量不足
      * @throws IllegalBlockSizeException          如果输入数据块大小非法
      * @throws BadPaddingException                如果填充机制检测到错误数据
      * @throws InvalidKeyException                如果加密密钥无效
      */
     public void encrypt(ByteBuf decryptByteBuf, ByteBuf encryptBytebuf) throws InvalidAlgorithmParameterException, ShortBufferException, IllegalBlockSizeException, BadPaddingException, InvalidKeyException {
         int sequenceNumber = decryptByteBuf.getUnsignedShort(2);
         PacketIndexEstimate estimate = estimatePacketIndex(sequenceNumber);
         // CSRC 列表和 RTP 头扩展保持明文，仅加密其后的媒体负载
         int headerLength = SrtpUtils.getHeaderLength(decryptByteBuf);
         encryptBytebuf.writeBytes(decryptByteBuf, 0, headerLength);
         int payloadLength = decryptByteBuf.readableBytes() - headerLength;
         int processedLength = calculationPayload(decryptByteBuf.nioBuffer(headerLength, payloadLength), encryptBytebuf.nioBuffer(headerLength, payloadLength), sequenceNumber, estimate.packetRoc());
         encryptBytebuf.writerIndex(encryptBytebuf.writerIndex() + processedLength);

         int length = decryptByteBuf.readableBytes();
         byte[] authTag = SrtpUtils.calculateAuthTag(encryptBytebuf.nioBuffer(), length, getKdf().getAuthKey(), estimate.packetRoc(), authTagLength);
         encryptBytebuf.writeBytes(authTag);

         // 密文和认证标签均生成成功后才提交发送序列状态
         commitPacketIndex(sequenceNumber, estimate);
     }

     /**
      * 表示基于当前已确认状态对指定 RTP 包作出的索引推测。
      *
      * @param packetRoc     本包认证和加解密应使用的 ROC
      * @param packetIndex   由 ROC 和 16 位序列号组成的 48 位包索引
      * @param advancesState 本包处理成功后是否应推进已确认状态
      */
     private record PacketIndexEstimate(int packetRoc, long packetIndex, boolean advancesState) {
     }
 }
