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
 package cn.duxinglan.media.impl.ice;


 import cn.duxinglan.ice.attribute.*;
 import cn.duxinglan.ice.message.StunMessage;
 import cn.duxinglan.media.core.context.ChannelContext;
 import cn.duxinglan.media.impl.TransportContext;
 import io.netty.buffer.ByteBuf;
 import lombok.extern.slf4j.Slf4j;

 import java.security.InvalidKeyException;
 import java.security.MessageDigest;
 import java.security.NoSuchAlgorithmException;
 import java.util.Optional;


 /**
  * IceProcessor 是一个负责处理 STUN 消息的类，主要用于解析和验证消息的完整性与认证信息。
  * 它在接收到消息后，基于用户身份标识（ufrag）查找相关的传输上下文，验证消息的合法性，
  * 并在必要时返回绑定成功消息。这在交互式连接建立（ICE）协议中用于 NAT 穿透和通信建立。
  * <p>
  * 主要功能如下：
  * 1. 解码接收到的 STUN 消息。
  * 2. 根据消息中的 USERNAME 属性解析用户名，并通过 IceProcessorEvent 接口查找传输上下文。
  * 3. 验证消息完整性，包括校验数据的消息认证码（Message Integrity）和指纹（Fingerprint）。
  * 4. 在验证通过情况下，发送绑定成功响应消息给对端。
  * <p>
  * TODO 当前ice实现退出逻辑。比如每15s没有收到数据 就应该关闭连接
  */
 @Slf4j
 public class IceProcessor {


     /**
      * 表示用于处理 ICE（交互式连接建立）的事件回调的接口实例。
      * <p>
      * iceProcessorEvent 是 IceProcessor 类的一个不可变（final）私有字段，
      * 它用于与外部环境交互，通过提供处理特定 ICE 事件（如查找传输上下文或处理传输上下文）的功能来协助 ICE 流程。
      * <p>
      * 依赖 IceProcessorEvent 接口的实现，相关功能包括：
      * 1. 根据 `ufrag` 查找相关的传输上下文（TransportContext）。
      * 2. 处理传输上下文的事件。
      * <p>
      * 此字段赋值在 IceProcessor 构造函数调用时传入，确保在对象创建时完成依赖注入。
      */
     private final IceProcessorEvent iceProcessorEvent;


     public IceProcessor(IceProcessorEvent iceProcessorEvent) {
         this.iceProcessorEvent = iceProcessorEvent;
     }

     /**
      * 处理接收的 STUN 消息数据包的逻辑。
      * <p>
      * 该方法的主要功能包括解码收到的数据包、验证消息的完整性以及根据特定的 STUN 属性更新通道状态。
      * 如果接收到正确的绑定请求消息，本方法会发送一个绑定响应消息，并根据消息的 USE-CANDIDATE 属性
      * 决定是否将当前通道标记为被选中。
      *
      * @param channelContext 通道上下文实例，提供远程地址、数据发送和缓冲区分配功能。
      * @param packet         收到的 STUN 数据包，包含需要处理的网络数据。
      */
     public void receiveProcess(ChannelContext channelContext, ByteBuf packet) {
         StunMessage.decode(packet).ifPresent(message -> {
             try {
                 UsernameAttribute attributes = (UsernameAttribute) message.getAttributes(AttributeType.USERNAME);
                 String[] username = attributes.getUsername().split(":");
                 Optional<TransportContext> byUfrag = iceProcessorEvent.findByUfrag(username[0]);
                 byUfrag.ifPresent(transportContext -> {
                     String password = transportContext.getLocal().pwd();
                     //校验数据
                     if (verifyData(message, password)) {
                         //这里要标志当前端口已经认证成功
                         StunMessage bindingSuccessMessage = StunMessage.createBindingSuccessMessage(password, message, channelContext.getRemoteAddress());
                         channelContext.send(bindingSuccessMessage);
                         PriorityAttribute priorityAttribute = (PriorityAttribute) message.getAttributes(AttributeType.PRIORITY);
                         UseCandidate useCandidate = (UseCandidate) message.getAttributes(AttributeType.USE_CANDIDATE);
                         if (useCandidate != null) {
                             log.debug("当前通道被选择：{}", channelContext.getRemoteAddress());
                             iceProcessorEvent.onTransportContext(channelContext, transportContext);
                         }
                     }
                 });
             } catch (Exception e) {
                 log.error(e.getMessage(), e);
             }
         });
     }


     public ByteBuf sendProcess(ChannelContext channelContext, StunMessage stunMessage) {
         int totalLength = stunMessage.getTotalLength();
         ByteBuf byteBuf = channelContext.allocateByteBuf(totalLength);
         stunMessage.writeTo(byteBuf);
         return byteBuf;
     }


     /**
      * 验证 STUN 消息的完整性与指纹的正确性。
      *
      * @param message  需要验证的 STUN 消息实例。
      * @param password 用于验证消息完整性的密码。
      * @return 如果消息完整性校验和指纹校验均通过，则返回 true，否则返回 false。
      */
     private boolean verifyData(StunMessage message, String password) {
         //校验数据完整性
         boolean messageIntegrity = checkMessageIntegrity(message, password);
         //校验指纹
         boolean verifyFingerprint = verifyFingerprint(message);
         return messageIntegrity && verifyFingerprint;
     }


     /**
      * 检查给定的 STUN 消息的完整性。
      *
      * @param message  要检查完整性的 STUN 消息实例。
      * @param password 用于计算消息完整性的密码。
      * @return 如果消息完整性验证通过，则返回 true；否则返回 false。
      */
     private boolean checkMessageIntegrity(StunMessage message, String password) {
         try {
             byte[] hmac = message.calculateMessageIntegrity(password, message.getByteBuf());
             //数据请求的数据进行比对
             MessageIntegrityAttribute stunAttribute = (MessageIntegrityAttribute) message.getAttributes(AttributeType.MESSAGE_INTEGRITY);
             byte[] messageIntegrity = stunAttribute.getMessageIntegrity();
             return MessageDigest.isEqual(hmac, messageIntegrity);
         } catch (NoSuchAlgorithmException | InvalidKeyException e) {
             log.error(e.getMessage(), e);
             return false;
         }
     }

     /**
      * 验证给定的 STUN 消息的指纹是否正确。
      *
      * @param message 需要验证的 STUN 消息实例。
      * @return 如果指纹验证通过，则返回 true；否则返回 false。
      */
     private boolean verifyFingerprint(StunMessage message) {
         long calcValue = message.calculateFingerprint(message.getByteBuf());
         FingerprintAttribute stunAttribute = (FingerprintAttribute) message.getAttributes(AttributeType.FINGERPRINT);
         return stunAttribute.getFingerprint() == calcValue;
     }

     /**
      * 根据固定头和 Magic Cookie 判断缓冲区是否包含 STUN 消息。
      * 该方法使用随机访问读取，不会改变缓冲区的读索引。
      *
      * @param packet 待判断的数据包
      * @return 如果数据包满足 STUN 消息的基本格式，则返回 true；否则返回 false
      */
     public boolean isStunMessage(ByteBuf packet) {
         int readerIndex = packet.readerIndex();
         return packet.readableBytes() >= StunMessage.STUN_DATA_HEADER_LENGTH
                 && (packet.getUnsignedByte(readerIndex) & 0xC0) == 0
                 && packet.getInt(readerIndex + 4) == StunMessage.STUN_COOKIE;
     }

     /**
      * IceProcessorEvent 接口定义了与 ICE（交互式连接建立）通信相关的事件处理方法。
      * 通过实现该接口，可以处理 ICE 过程中涉及的传输上下文以及 Ufrag（用户名片段）的查找。
      * <p>
      * 该接口的主要职责包括：
      * 1. 查找与指定 Ufrag 关联的传输上下文。
      * 2. 处理传输上下文事件。
      */
     public interface IceProcessorEvent {


         Optional<TransportContext> findByUfrag(String ufrag);

         void onTransportContext(ChannelContext channelContext, TransportContext transportContext);

     }
 }
