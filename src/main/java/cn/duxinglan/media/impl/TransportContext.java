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
 package cn.duxinglan.media.impl;


 import cn.duxinglan.ice.IceEndpoint;
 import cn.duxinglan.media.core.MediaSession;
 import cn.duxinglan.media.impl.dtls.DTLSKeyMaterial;
 import cn.duxinglan.media.impl.dtls.DtlsCertificateGenerator;
 import lombok.Data;
 import lombok.extern.slf4j.Slf4j;

 /**
  * 代表一个传输上下文，用于建立和维护媒体传输相关的参数和状态。
  * 负责管理本地和远端的 ICE 端点，以及 DTLS 密钥材料。
  */
 @Slf4j
 @Data
 public class TransportContext {

     /**
      * 表示一个用于管理媒体会话的核心对象。
      * MediaSession 是媒体流处理的抽象接口，
      * 用于在传输上下文中管理媒体会话的生命周期以及
      * RTP(RTP 数据流)和 RTCP(实时传输控制协议)交互。
      * <p>
      * 该变量用于定义与传输相关的会话实例，支持以下功能：
      * 1. 处理传入的 RTP 数据包。
      * 2. 管理媒体路由器（Router）的注册。
      * 3. 添加或移除媒体通道上下文。
      * 4. 处理 RTCP 协议数据包以进行会话监控和控制。
      * 5. 释放会话资源。
      */
     private final MediaSession session;

     /**
      * 表示本地的 ICE 端点信息。
      * <p>
      * 该变量包含与本地 ICE 端点相关的用户名片段 (ufrag) 和密码 (pwd)，
      * 用于在交互式连接建立 (ICE) 流程中进行身份验证和通信协商。
      * <p>
      * 该端点用于通过 STUN 和 TURN 服务器与远程端点建立连接，
      * 以支持点对点媒体流传输或媒体会话的建立。
      */
     private IceEndpoint local;

     /**
      * 表示远端的 ICE 端点信息。
      * <p>
      * 该变量包含与远端 ICE 端点相关的用户名片段 (ufrag) 和密码 (pwd)，
      * 用于在交互式连接建立 (ICE) 流程中标识和验证通信对端。
      * <p>
      * 此远端端点通过 STUN 或 TURN 服务器，协助与本地端点建立点对点连接，
      * 支持媒体流传输或媒体会话建立所需的连接管理功能。
      */
     private IceEndpoint remote;

     /**
      * 表示 DTLS (Datagram Transport Layer Security) 密钥材料，包含建立安全通信所需的关键信息。
      * <p>
      * 该变量包含以下核心组件：
      * 1. 公私钥对 (KeyPair)：包含用于 DTLS 握手期间的加密和签名的私钥和公钥。
      * 2. X.509 证书 (X509Certificate)：用于身份验证的数字证书，证明密钥的合法性。
      * 3. 加密工具 (BcTlsCrypto)：使用 Bouncy Castle 提供的加密实现，支持 DTLS 协议所需的操作。
      * <p>
      * 该对象用于支持媒体会话中的 DTLS 握手流程，包括密钥生成、签名、身份验证以及通信保护。
      * <p>
      * 在传输上下文中，该字段主要用于建立安全的媒体传输连接，保障数据的保密性和完整性。
      */
     private DTLSKeyMaterial dtlsKeyMaterial;

     public TransportContext(MediaSession session) throws Exception {
         this.session = session;
         this.dtlsKeyMaterial = DtlsCertificateGenerator.generateDTLSKeyMaterial();
     }
 }
