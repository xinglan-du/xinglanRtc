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
 package cn.duxinglan.media.impl.webrtc.sdp;

 import java.nio.charset.StandardCharsets;
 import cn.duxinglan.media.impl.context.InboundMediaContext;
 import cn.duxinglan.media.impl.context.MediaContext;
 import cn.duxinglan.media.impl.context.OutboundMediaContext;
 import cn.duxinglan.media.impl.dtls.DTLSKeyMaterial;
 import cn.duxinglan.media.impl.ice.LocalIceInfo;
 import cn.duxinglan.media.impl.signaling.sdp.RTCSessionDescriptionInit;
 import cn.duxinglan.media.impl.webrtc.MediaLineInfo;
 import cn.duxinglan.media.impl.webrtc.ExtensionManager;
 import cn.duxinglan.sdp.entity.type.MediaDirectionType;
 import cn.duxinglan.media.impl.webrtc.sdp.extmap.Extension;
 import cn.duxinglan.media.impl.webrtc.sdp.extmap.ExtensionType;
 import cn.duxinglan.media.module.CacheModel;
 import cn.duxinglan.sdp.entity.IceInfo;
 import cn.duxinglan.sdp.entity.MediaDescription;
 import cn.duxinglan.sdp.entity.SessionDescription;
 import cn.duxinglan.sdp.entity.media.*;
 import cn.duxinglan.sdp.entity.rtp.FmtpAttributes;
 import cn.duxinglan.sdp.entity.rtp.PayloadRole;
 import cn.duxinglan.sdp.entity.rtp.RtcpFeedback;
 import cn.duxinglan.media.impl.protocol.rtp.payload.NegotiatedRtpPayload;
 import cn.duxinglan.sdp.entity.rtp.RtpPayload;
 import cn.duxinglan.sdp.entity.session.*;
 import cn.duxinglan.sdp.entity.ssrc.SSRC;
 import cn.duxinglan.sdp.entity.ssrc.SsrcGroup;
 import cn.duxinglan.sdp.entity.type.MediaInfoType;
 import cn.duxinglan.sdp.entity.type.RTCSdpType;
 import cn.duxinglan.sdp.parse.SdpParser;
 import lombok.Data;
 import lombok.Getter;
 import lombok.extern.slf4j.Slf4j;
 import org.jspecify.annotations.NonNull;
 import org.jspecify.annotations.Nullable;
 import java.util.*;
 import java.util.concurrent.atomic.AtomicInteger;
 import java.util.stream.Collectors;

 /**
  * WebrtcProcessor类用于管理和处理WebRTC会话中的核心逻辑，包括会话描述的创建、远程和本地描述的设置、
  * 媒体信息的管理、RTP负载配置等功能。
  * <p>
  * 该类通过依赖 DTLSKeyMaterial 和 IWebrtcProcessorEvent 进行初始化，在 WebRTC 会话的信令协商和媒体流处理
  * 中发挥核心作用。
  */
 @Data
 @Slf4j
 public class WebrtcProcessor implements MediaContext {


     private final Object lock = new Object();
     /**
      * 用于存储 WebRTC 传输会话中 DTLS 换密所需的证书密钥材料。
      */
     private final DTLSKeyMaterial keyMaterial;


     /**
      * 当前会话的 MID 到 SDP 媒体行信息的映射，保留媒体行的插入顺序。
      * 每条媒体行分别保存发送和接收参数；SSRC 映射位于对应的 Info 中。
      * 由所属会话执行器串行读写，协商期间的暂存替换受 lock 保护。
      */
     private Map<String, MediaLineInfo> mediaLineInfoMap = new LinkedHashMap<>();


     private AtomicInteger processorMid = new AtomicInteger(0);

     /**
      * 表示本地 ICE（Interactive Connectivity Establishment）信息的实例。
      * 此字段用于存储 WebRTC 处理过程中本地的 ICE 配置信息。
      * <p>
      * 在 WebRTC 会话中，ICE 信息包含了网络候选项列表以及与连接建立相关的其他信息，
      * 用于在端到端通信中选择最佳的网络路径。
      * <p>
      * 在 WebrtcProcessor 类中，此字段可能被用作处理本地网络连接的依据，
      * 并与远端的 ICE 信息进行配合，完成网络通信的协商及建立。
      */
     private final LocalIceInfo localIceInfo;

     private final IWebrtcProcessorEvent webrtcProcessorEvent;


     /**
      * 表示WebRTC处理器中本地会话描述信息的变量。
      * <p>
      * localSessionDescription包含通过WebRTC协议生成的本地Session Description Protocol (SDP)信息。
      * 它定义了本地端的媒体配置，如音频和视频编码类型、网络候选人等。
      * 该变量通常用于WebRTC的信令阶段，与远端会话描述信息配对，协商完成媒体数据的传输参数。
      */
     private SessionDescription localSessionDescription;

     /** 本地 SDP 会话身份在端点存活期间固定。 */
     private final Origin localOrigin;

     /** 本地 SDP 版本，每次生成新的描述递增。 */
     private final AtomicInteger localDescriptionVersion = new AtomicInteger(0);

     /**
      * 表示远端的会话描述信息。
      * 该变量用于存储远端传递的会话描述(Session Description Protocol, SDP)，
      * 其内容中包含了连接协商过程中必要的信息，如媒体类型、编码格式、网络地址等。
      * 这个会话描述通常在 WebRTC 的信令流程中由对等方发送，用于设置或更新 WebRTC 连接的远程会话配置。
      */
     private SessionDescription remoteSessionDescription;


     private List<RtpPayload> videoRtpPayloads = new ArrayList<>();

     private List<RtpPayload> audioRtpPayloads = new ArrayList<>();

     /** 默认 RTP 扩展 ID 的递增分配器，初始值为 1，音视频共用。 */
     private final AtomicInteger defaultExtensionIdIndex = new AtomicInteger(1);

     /** 默认 RTP 扩展 ID 到类型的映射，按各扩展适用的媒体类型配置到媒体行。 */
     private Map<Integer, ExtensionType> defaultExtensionTypes = new HashMap<>();

     /** 当前 Offer/Answer 阶段，只在所属会话执行器中修改。 */
     private NegotiationState negotiationState = NegotiationState.STABLE;

     /** 源会话和源 MID 到下行 MID 的关联，用于停止后的原位恢复。 */
     private final Map<SourceTrack, String> sourceTrackMids = new HashMap<>();

     /** 最近一次已完成协商的媒体行顺序，后续 Offer 不得删除或重排。 */
     private List<String> negotiatedMids = List.of();

     /** Offer/Answer 的内部阶段，不参与协议编码或持久化。 */
     private enum NegotiationState {
         /** 可以开始新一轮协商。 */
         STABLE,
         /** 已发出本地 Offer，等待远端 Answer。 */
         HAVE_LOCAL_OFFER,
         /** 正在处理远端 Offer，暂缓本地媒体发布或订阅变化产生的 Offer。 */
         PROCESSING_REMOTE_OFFER
     }

     /**
      * 唯一标识发布者的一条轨道，不跨会话复用 MID。
      * @param sessionId 发布会话标识
      * @param mid 发布会话内的 MID
      */
     private record SourceTrack(String sessionId, String mid) { }

     /** 等待合并到下一份本地 Offer 的媒体发布和订阅变化。 */
     private boolean isUpdateMediaLine = false;

     /** 信令已经绑定，可以发送本地 Offer。由协商锁保护。 */
     private boolean signalingReady = false;

     private ExtMapAllowMixed extMapAllowMixed = WebrtcSdpDefault.defaultExtMapAllowMixed(true);

     @Getter
     private WebrtcSDPOutboundMediaContext webrtcSDPOutboundMediaContext = new WebrtcSDPOutboundMediaContext();

     @Getter
     private WebrtcSDPInboundMediaContext webrtcSDPInboundMediaContext = new WebrtcSDPInboundMediaContext();


     public WebrtcProcessor(DTLSKeyMaterial keyMaterial, IWebrtcProcessorEvent webrtcProcessorEvent) {
         this.keyMaterial = keyMaterial;
         this.webrtcProcessorEvent = webrtcProcessorEvent;
         this.localIceInfo = new LocalIceInfo();
         this.localOrigin = WebrtcSdpDefault.defaultOrigin("-", CacheModel.getLocalAddress());
         initRtpPayloads();
         initDefaultExtensions();


         //默认offer有一个空的数据 用于交换数据
         try {
             MediaLineInfo nullVideoMediaLineInfo = WebrtcSdpDefault.createNullVideoMediaLineInfo(getMid());
             addWebrtcSenderProcessor(nullVideoMediaLineInfo);
             MediaLineInfo nullAudioMediaLineInfo = WebrtcSdpDefault.createNullAudioMediaLineInfo(getMid());
             addWebrtcSenderProcessor(nullAudioMediaLineInfo);
         } catch (Exception e) {
             log.error(e.getMessage(), e);
         }
     }

     /**
      * 初始化音视频共用的默认 RTP 扩展表，媒体适用范围由扩展类型定义。
      */
     private void initDefaultExtensions() {
         // 保持既有编号：视频 toffset 使用 ID 1，音视频通用 MID 使用 ID 2。
         defaultExtensionTypes.put(defaultExtensionIdIndex.getAndIncrement(), ExtensionType.TRANSMISSION_TIME_OFFSET_EXTENSION);
         defaultExtensionTypes.put(defaultExtensionIdIndex.getAndIncrement(), ExtensionType.MID);
     }

     /**
      * 初始化 RTP 负载类型配置。
      * <p>
      * 此方法用于将默认的音视频 RTP 负载类型填充到对应的 `audioRtpPayloads` 和 `videoRtpPayloads` 映射中，
      * 以支持 WebRTC 会话的 RTP 协商。
      * <p>
      * 功能描述：
      * 1. 为视频流配置默认的 VP8 和 VP8 RTX 的 RTP 负载类型。
      * 2. 为音频流配置默认的 OPUS 和 OPUS RED 的 RTP 负载类型。
      * 3. 将每个 RTP 负载类型按照其 payload type 值映射到对应的位置。
      * <p>
      * 注意事项：
      * - 该方法需要依赖默认配置类 `WebrtcSdpDefault` 提供 VP8、VP8 RTX、OPUS 和 OPUS RED
      * 等 RTP 负载类型的定义。
      * - RTP 配置必须满足 WebRTC 规范要求，并与远端设备协同工作。
      * <p>
      * 设计用途：
      * - 此方法通常在初始化阶段调用，用于完成 RTP 支持的预设。
      * - 配置完成后，`audioRtpPayloads` 和 `videoRtpPayloads` 将作为 RTP 协商的参考基础，
      * 用于构建或解析 SDP 描述。
      */
     private void initRtpPayloads() {
         WebrtcSdpDefault.defaultVideoRtpPayload(this.videoRtpPayloads);
         WebrtcSdpDefault.defaultAudioRtpPayload(this.audioRtpPayloads);
     }


     /** 信令绑定后发出首份本地 Offer，并合并已加入的订阅媒体行。 */
     public void init() {
         synchronized (lock) {
             signalingReady = true;
             isUpdateMediaLine = true;
             sendOffer();
         }
     }


     /** 在稳定状态合并媒体发布和订阅变化，一次只允许一份本地 Offer 等待确认。 */
     private void sendOffer() {
         synchronized (lock) {
             // 路由可能在信令绑定前加入订阅，首份 Offer 必须等到能够发送时才进入待确认状态。
             if (signalingReady && negotiationState == NegotiationState.STABLE && isUpdateMediaLine) {
                 try {
                     RTCSessionDescriptionInit offer = createOffer();
                     negotiationState = NegotiationState.HAVE_LOCAL_OFFER;
                     isUpdateMediaLine = false;
                     webrtcProcessorEvent.onSendOffer(offer);
                 } catch (Exception e) {
                     log.error(e.getMessage(), e);
                 }
             }
         }


     }

     /**
      * 创建本地会话描述(Session Description)的方法。
      * <p>
      * 此方法用于生成一个包含本地媒体会话信息的 SessionDescription 对象。
      * 生成的会话描述符合 WebRTC SDP 协议的要求，包含基本的会话信息及媒体描述信息。
      * <p>
      * 功能描述：
      * - 初始化会话描述的版本、源、会话名称、时间等基本字段。
      * - 生成 BUNDLE 和扩展映射配置信息。
      * - 根据现有媒体行信息生成相应的媒体描述并进行绑定。
      * <p>
      * 注意事项：
      * - 方法依赖默认配置类 WebrtcSdpDefault 为会话描述填充默认值。
      * - 如果媒体信息映射为空或异常，会导致对应的媒体描述生成失败。
      * - 在执行过程中可能会抛出异常，使用方需要通过异常处理机制捕获。
      *
      * @return SessionDescription 生成的本地会话描述对象，包含所有相关媒体流和会话配置。
      * @throws Exception 如果在生成会话描述过程中出现错误，抛出该异常。
      */
     private SessionDescription createLocalSessionDescription() throws Exception {
         SessionDescription offer = new SessionDescription();
         offer.setVersion(WebrtcSdpDefault.defaultVersion());
         // RFC 3264 第 8 节：同一会话复用 session-id，描述变化时递增版本。
         offer.setOrigin(new Origin(localOrigin.username(), localOrigin.sessionId(), localDescriptionVersion.incrementAndGet(),
                 localOrigin.networkType(), localOrigin.addressType(), localOrigin.unicastAddress()));
         offer.setSessionName(WebrtcSdpDefault.defaultSessionName(null));
         offer.setTiming(WebrtcSdpDefault.defaultTiming());

         Bundle bundle = WebrtcSdpDefault.defaultBundle();
         offer.setBundle(bundle);
         offer.setExtMapAllowMixed(this.extMapAllowMixed);
         offer.setMSid(WebrtcSdpDefault.defaultMsid());

         for (Map.Entry<String, MediaLineInfo> mediaInfoMap : mediaLineInfoMap.entrySet()) {
             bundle.addMid(mediaInfoMap.getKey());
             MediaDescription mediaDescription = createMediaDescription(mediaInfoMap.getValue());
             offer.addMediaDescription(mediaDescription);
         }

         return offer;
     }

     /**
      * 生成当前轨道的媒体描述，统一按适用媒体类型添加扩展，停用轨道保留 MID 和媒体行位置。
      * @param mediaLineInfo 当前轨道
      * @return 本地媒体行
      * @throws Exception 媒体参数生成失败时抛出
      */
     private MediaDescription createMediaDescription(MediaLineInfo mediaLineInfo) throws Exception {
         MediaDescription mediaDescription = new MediaDescription();
         mediaDescription.setInfo(WebrtcSdpDefault.defaultInfo(mediaLineInfo.getMediaInfoType()));
         if (mediaLineInfo.isRejected()) {
             Info info = mediaDescription.getInfo();
             mediaDescription.setInfo(new Info(info.type(), 0, info.transportType()));
         }
         mediaDescription.setConnection(WebrtcSdpDefault.defaultConnection());
         mediaDescription.setRtcpConnection(WebrtcSdpDefault.defaultRtcpConnection());
         mediaDescription.setIceInfo(localIceInfo.getLocalIceInfo());
         mediaDescription.setFingerprint(WebrtcSdpDefault.defaultFingerprint(keyMaterial.getFingerprint()));
         mediaDescription.setSetup(WebrtcSdpDefault.defaultSetup());
         mediaDescription.setMId(WebrtcSdpDefault.defaultMid(mediaLineInfo.getMid()));
         mediaDescription.setMediaDirection(WebrtcSdpDefault.defaultMediaDirection(mediaLineInfo));
         mediaDescription.setRtcpMux(WebrtcSdpDefault.defaultRtcpMux());

         if (mediaLineInfo.getMediaInfoType() == MediaInfoType.VIDEO) {
             for (RtpPayload videoRtpPayload : videoRtpPayloads) {
                 mediaDescription.addRtpPayload(videoRtpPayload);
             }
         }

         if (mediaLineInfo.getMediaInfoType() == MediaInfoType.AUDIO) {
             for (RtpPayload audioRtpPayload : audioRtpPayloads) {
                 mediaDescription.addRtpPayload(audioRtpPayload);
             }
         }

         // 未限定媒体类型的扩展适用于音视频，其余只加入匹配的媒体行。
         for (Extension extension : mediaLineInfo.getExtensions()) {
             if (extension.mediaInfoType() == null
                     || extension.mediaInfoType() == mediaLineInfo.getMediaInfoType()) {
                 mediaDescription.addExtMap(new ExtMap(extension.extensionId(), extension.value().getValue()));
             }
         }

         // 已有发布轨道沿用已协商能力；新增订阅不能给其他媒体行重新加入默认 PT。
         if (mediaLineInfo.isReadOnly() && mediaLineInfo.getReadInfo() != null) {
             Map<Integer, RtpPayload> inboundPayloads = mediaLineInfo.getReadInfo().getRtpPayloads();
             Map<Integer, RtpPayload> supported = mediaDescription.getRtpPayloads();
             supported.entrySet().removeIf(entry -> !entry.getValue().hasSameFormat(inboundPayloads.get(entry.getKey())));
             removeUnboundPayloads(supported);
             supported.replaceAll((pt, payload) -> intersectFeedback(payload, inboundPayloads.get(pt)));
         }

         if (mediaLineInfo.getSendInfo() != null) {
             MediaLineInfo.Info sendInfo = mediaLineInfo.getSendInfo();
             if (sendInfo.getSsrcMap() != null) {
                 Map<Long, SSRC> ssrcMap = sendInfo.getSsrcMap();
                 List<SsrcGroup> ssrcGroups = sendInfo.getSsrcGroups();
                 mediaDescription.setSsrcGroups(ssrcGroups);
                 mediaDescription.setSsrcMap(ssrcMap);
                 for (Map.Entry<Long, SSRC> longSSRCEntry : ssrcMap.entrySet()) {
                     SSRC value = longSSRCEntry.getValue();
                     mediaDescription.setMsid(WebrtcSdpDefault.defaultMsid(value.getStreamId()));
                 }
             }
         }


         return mediaDescription;
     }


     private String getMid() {
         String mid;
         do {
             mid = String.valueOf(processorMid.getAndIncrement());
         } while (mediaLineInfoMap.containsKey(mid));

         return mid;
     }

     /**
      * 登记本地媒体行，并按适用媒体类型配置默认扩展。
      * @param mediaLineInfo 待登记的媒体行
      */
     private void addWebrtcSenderProcessor(MediaLineInfo mediaLineInfo) {
         if (!mediaLineInfoMap.containsKey(mediaLineInfo.getMid())) {

             addDefaultExtensions(mediaLineInfo);
             log.debug("添加一个sdp行");
             mediaLineInfoMap.put(mediaLineInfo.getMid(), mediaLineInfo);
         }
     }

     /**
      * 将默认表中通用或媒体类型匹配的扩展配置到当前媒体行。
      * @param mediaLineInfo 待配置扩展的媒体行
      */
     private void addDefaultExtensions(MediaLineInfo mediaLineInfo) {
         for (Map.Entry<Integer, ExtensionType> entry : defaultExtensionTypes.entrySet()) {
             ExtensionType extensionType = entry.getValue();
             MediaInfoType applicableMediaType = extensionType.getInfoType();
             // 通用扩展沿用同一个 ID，保证 BUNDLE 内音视频的 MID 编号一致。
             if (extensionType.supportsMediaType(mediaLineInfo.getMediaInfoType())) {
                 mediaLineInfo.addExtension(new Extension(entry.getKey(), extensionType, applicableMediaType));
             }
         }
     }

     /**
      * 提交一条远端媒体行的接收状态，清除已停用轨道的旧 SSRC 和扩展。
      * @param remote 已完成整轮校验的远端媒体行
      */
     private void addWebrtcReadProcessor(MediaDescription remote) {
         String mid = remote.getMId().id();
         MediaLineInfo line = mediaLineInfoMap.computeIfAbsent(mid,
                 ignored -> new MediaLineInfo(remote.getInfo().type(), mid, false, false));
         //如果是对方创建的媒体行，按照对方媒体行的方向进行设置，否则是双向可收发
         MediaDirectionType direction = remote.getMediaDirection() == null
                 ? MediaDirectionType.SENDRECV : remote.getMediaDirection().type();
         //是否允许服务端接受，就是发送端是否会发送数据
         boolean receiving = remote.getInfo().port() != 0
                 && (direction == MediaDirectionType.SENDONLY || direction == MediaDirectionType.SENDRECV);
         line.setRejected(remote.getInfo().port() == 0);
         MediaLineInfo.Info previousInfo = line.getReadInfo();
         line.setReadOnly(receiving);
         line.setReadInfo(null);
         line.setReceiveExtensionManager(new ExtensionManager());
         if (!receiving) {
             return;
         }
         // 当前仍按 SDP 声明的 SSRC 分流；无 SSRC 时不发布虚假的活动轨道。
         MediaLineInfo.Info readInfo = new MediaLineInfo.Info();
         // 方向仍允许发送但未重申 SSRC 时，保留同 MID 已知关联；不能仅凭字段缺失判断停止。
         boolean reuseSsrc = remote.getSsrcMap().isEmpty() && previousInfo != null;
         readInfo.setSsrcMap(new LinkedHashMap<>(reuseSsrc ? previousInfo.getSsrcMap() : remote.getSsrcMap()));
         readInfo.setRtpPayloads(new LinkedHashMap<>(remote.getRtpPayloads()));
         readInfo.setSsrcGroups(new ArrayList<>(reuseSsrc ? previousInfo.getSsrcGroups() : remote.getSsrcGroups()));
         // 按媒体行的有效方向和适用类型登记可接收扩展。
         for (ExtMap extension : remote.getExtMap().values()) {
             if (extension.allowsSending(remote.getMediaDirection())) {
                 resolveRemoteExtensionType(extension, line.getMediaInfoType()).ifPresent(type ->
                         line.getReceiveExtensionManager().put(new Extension(extension.key(), type, line.getMediaInfoType())));
             }
         }
         line.setReadInfo(readInfo);
     }

     /**
      * 处理一轮完整的 Offer/Answer，再向媒体会话提交 MID 状态。
      * 服务端在 Offer 冲突时保留自己的 Offer，由 Demo 回滚并重试本地变化。
      * @param description 远端 SDP 及信令类型
      * @throws IllegalArgumentException 媒体行身份、顺序或 SSRC 非法时抛出
      * @throws IllegalStateException 无法生成有效应答时抛出
      */
     public void setRemoteDescription(RTCSessionDescriptionInit description) {
         synchronized (lock) {
             if (description.type() == RTCSdpType.OFFER
                     && negotiationState == NegotiationState.HAVE_LOCAL_OFFER) {
                 log.debug("本地Offer尚未确认，忽略冲突的远端Offer，等待远端回滚重试");
                 return;
             }
             if (description.type() == RTCSdpType.ANSWER
                     && negotiationState != NegotiationState.HAVE_LOCAL_OFFER) {
                 log.warn("没有待确认的本地Offer，忽略迟到Answer");
                 return;
             }
             SessionDescription remote = SdpParser.parse(description.sdp());
             validateRemoteDescription(remote, description.type());
             if (description.type() == RTCSdpType.OFFER) {
                 negotiationState = NegotiationState.PROCESSING_REMOTE_OFFER;
                 Map<String, MediaLineInfo> previous = mediaLineInfoMap;
                 Map<String, MediaLineInfo> proposed;
                 SessionDescription answer;
                 String answerSdp;
                 mediaLineInfoMap = copyMediaLines(previous);
                 try {
                     // 编码成功前只修改暂存媒体行，非法参数不能撤销上一轮有效发布。
                     remote.getMediaDescriptions().forEach(this::addWebrtcReadProcessor);
                     answer = createAnswer(remote);
                     answerSdp = sessionDescriptionToWebrtcStr(answer);
                     proposed = mediaLineInfoMap;
                 } catch (Exception e) {
                     log.error("生成远端Offer的应答失败，保留上一轮媒体状态", e);
                     negotiationState = NegotiationState.STABLE;
                     throw new IllegalStateException("无法生成远端Offer的应答", e);
                 } finally {
                     mediaLineInfoMap = previous;
                 }
                 try {
                     applyMediaLines(proposed);
                     setLocalDescription(answer);
                     applyNegotiatedFormats(remote);
                     commitRemoteDescription(remote);
                     webrtcProcessorEvent.onAnswer(new RTCSessionDescriptionInit(RTCSdpType.ANSWER, answerSdp));
                 } finally {
                     negotiationState = NegotiationState.STABLE;
                 }
             } else {
                 // Answer 必须严格对应待确认 Offer，再提交上下行状态。
                 remote.getMediaDescriptions().forEach(this::addWebrtcReadProcessor);
                 applyNegotiatedFormats(remote);
                 commitRemoteDescription(remote);
                 negotiationState = NegotiationState.STABLE;
             }
             sendOffer();
         }
     }

     /**
      * 查找当前媒体行支持的远端扩展类型。
      * @param extension 远端声明的扩展映射
      * @param mediaInfoType 当前媒体行类型
      * @return 已实现且适用于该媒体行的扩展类型
      */
     private static Optional<ExtensionType> resolveRemoteExtensionType(ExtMap extension, MediaInfoType mediaInfoType) {
         // 当前已实现的扩展无需附加参数，未知参数不纳入协商。
         if (!extension.attributes().isEmpty()) {
             return Optional.empty();
         }
         return ExtensionType.forValue(extension.value()).filter(type -> type.supportsMediaType(mediaInfoType));
     }

     /**
      * 为暂存轨道生成与远端 Offer 对应的 Answer，限制方向和格式。
      * @param remote 已校验的远端 Offer
      * @return 与 Offer 同序且不包含额外媒体行的本地 Answer
      * @throws Exception 本地媒体参数无法生成时抛出
      */
     private SessionDescription createAnswer(SessionDescription remote) throws Exception {
         SessionDescription answer = createLocalSessionDescription();
         answer.setExtMapAllowMixed(new ExtMapAllowMixed(remote.getExtMapAllowMixed() != null
                 && remote.getExtMapAllowMixed().value()));
         Map<String, MediaDescription> descriptions = new LinkedHashMap<>();
         answer.getMediaDescriptions().forEach(line -> descriptions.put(line.getMId().id(), line));
         // RFC 3264 第 6 节：Answer 只包含本轮 Offer 的媒体行，并保持相同顺序。
         answer.setMediaDescriptions(remote.getMediaDescriptions().stream()
                 .map(line -> descriptions.get(line.getMId().id())).toList());
         answer.getBundle().getMid().retainAll(remote.getMediaDescriptions().stream()
                 .map(line -> line.getMId().id()).toList());
         for (MediaDescription offered : remote.getMediaDescriptions()) {
             MediaDescription accepted = descriptions.get(offered.getMId().id());
             MediaDirectionType direction = offered.getMediaDirection() == null
                     ? MediaDirectionType.SENDRECV : offered.getMediaDirection().type();
             boolean send = mediaLineInfoMap.get(offered.getMId().id()).isSendOnly()
                     && offered.getInfo().port() != 0
                     && (direction == MediaDirectionType.RECVONLY || direction == MediaDirectionType.SENDRECV);
             boolean receive = mediaLineInfoMap.get(offered.getMId().id()).isReadOnly();
             accepted.setMediaDirection(new MediaDirection(send
                     ? (receive ? MediaDirectionType.SENDRECV : MediaDirectionType.SENDONLY)
                     : (receive ? MediaDirectionType.RECVONLY : MediaDirectionType.INACTIVE)));
             // RFC 8285 第 7 节：应答沿用 Offer 的 ID，并从本地视角反转扩展方向。
             accepted.setExtMapAllowMixed(offered.isExtMapAllowMixed());
             accepted.getExtMap().clear();
             for (ExtMap extension : offered.getExtMap().values()) {
                 if (resolveRemoteExtensionType(extension, offered.getInfo().type()).isEmpty()) {
                     continue;
                 }
                 boolean extensionSend = send && extension.allowsReceiving(offered.getMediaDirection());
                 boolean extensionReceive = receive && extension.allowsSending(offered.getMediaDirection());
                 if (extensionSend || extensionReceive) {
                     accepted.addExtMap(new ExtMap(extension.key(), extension.value(), extensionSend
                             ? (extensionReceive ? MediaDirectionType.SENDRECV : MediaDirectionType.SENDONLY)
                             : MediaDirectionType.RECVONLY, ""));
                 }
             }
             // Answer 不引入对端未提供的 PT，沿用对端实际提供的格式参数。
             accepted.getRtpPayloads().entrySet().removeIf(entry -> {
                 RtpPayload source = offered.getRtpPayloads().get(entry.getKey());
                 RtpPayload supported = entry.getValue();
                 return source == null || !source.getEncodingName().equalsIgnoreCase(supported.getEncodingName())
                         || source.getClockRate() != supported.getClockRate()
                         || !Objects.equals(source.getChannels(), supported.getChannels())
                         || !Objects.equals(source.getFmtp(), supported.getFmtp());
             });
             removeUnboundPayloads(accepted.getRtpPayloads());
             if (accepted.getRtpPayloads().isEmpty()) {
                 log.warn("远端媒体行没有当前统一PT表支持的格式，mid:{}", offered.getMId().id());
                 throw new IllegalArgumentException("媒体行没有可协商的格式");
             }
             // 保留本地与远端反馈交集，不能在生成 Answer 后重新恢复远端全部能力。
             accepted.getRtpPayloads().replaceAll((pt, payload) -> intersectFeedback(payload, offered.getRtpPayloads().get(pt)));
             MediaLineInfo negotiated = mediaLineInfoMap.get(offered.getMId().id());
             if (negotiated.getReadInfo() != null) {
                 negotiated.getReadInfo().setRtpPayloads(new LinkedHashMap<>(accepted.getRtpPayloads()));
             }
             if (!send) {
                 accepted.setSsrcMap(new LinkedHashMap<>());
                 accepted.setSsrcGroups(new ArrayList<>());
                 accepted.setMsid(null);
             }
         }
         return answer;
     }

     /**
      * 复制远端格式并仅保留双方支持的 RTCP 反馈，避免修改共享默认表或上一轮快照。
      * @param local 本地支持的格式及反馈
      * @param remote 远端协商的同一格式
      * @return 独立的载荷协商结果
      */
     private static RtpPayload intersectFeedback(RtpPayload local, RtpPayload remote) {
         RtpPayload negotiated = CacheModel.getObjectMapper().convertValue(remote, RtpPayload.class);
         Set<RtcpFeedback> feedback = new LinkedHashSet<>();
         if (local.getRtcpFeedbacks() != null && remote.getRtcpFeedbacks() != null) {
             feedback.addAll(remote.getRtcpFeedbacks());
             feedback.retainAll(local.getRtcpFeedbacks());
         }
         negotiated.setRtcpFeedbacks(feedback.isEmpty() ? null : feedback);
         return negotiated;
     }

     /**
      * 提交暂存轨道的接收状态，保留现有上下文对象供 Producer 和 Consumer 使用。
      * @param proposed 本轮生成 Answer 时使用的媒体行
      */
     private void applyMediaLines(Map<String, MediaLineInfo> proposed) {
         proposed.forEach((mid, line) -> {
             MediaLineInfo existing = mediaLineInfoMap.get(mid);
             if (existing == null) {
                 mediaLineInfoMap.put(mid, line);
             } else {
                 existing.setReadOnly(line.isReadOnly());
                 existing.setReadInfo(line.getReadInfo());
                 existing.setRejected(line.isRejected());
                 existing.setReceiveExtensionManager(line.getReceiveExtensionManager());
             }
         });
     }

     /**
      * 复制待协商媒体行，避免生成 Answer 失败时污染正在使用的媒体上下文。
      * @param previous 上一轮媒体行
      * @return 独立媒体行集合，已确认格式及下行参数保持原对象引用
      */
     private Map<String, MediaLineInfo> copyMediaLines(Map<String, MediaLineInfo> previous) {
         Map<String, MediaLineInfo> copies = new LinkedHashMap<>();
         previous.forEach((mid, line) -> {
             MediaLineInfo copy = new MediaLineInfo(line.getMediaInfoType(), mid, line.isSendOnly(), line.isReadOnly());
             copy.setRejected(line.isRejected());
             copy.setExtMapAllowMixed(line.isExtMapAllowMixed());
             copy.setSendInfo(line.getSendInfo());
             copy.setReadInfo(line.getReadInfo());
             copy.setAcceptedSendPayloads(line.getAcceptedSendPayloads());
             copy.setAcceptedSendExtensions(line.getAcceptedSendExtensions());
             copy.setExtensionManager(line.getExtensionManager());
             copy.setReceiveExtensionManager(line.getReceiveExtensionManager());
             copies.put(mid, copy);
         });
         return copies;
     }

     /**
      * 校验整轮媒体行身份与 SSRC，不允许半轮更新或静默覆盖另一条轨道。
      * @param remote 远端会话描述
      * @param type Offer 或 Answer
      * @throws IllegalArgumentException 媒体行顺序、类型或 SSRC 非法时抛出
      */
     private void validateRemoteDescription(SessionDescription remote, RTCSdpType type) {
         List<String> mids = new ArrayList<>();
         Set<Long> ssrcs = new HashSet<>();
         for (MediaDescription line : remote.getMediaDescriptions()) {
             if (line.getInfo() == null) {
                 log.warn("远端SDP缺少媒体行基本参数");
                 throw new IllegalArgumentException("媒体行必须提供有效媒体参数");
             }
             if (line.getMId() == null || line.getMId().id() == null || line.getMId().id().isBlank()
                     || mids.contains(line.getMId().id())) {
                 log.warn("远端SDP缺少MID或包含重复MID");
                 throw new IllegalArgumentException("媒体行MID必须唯一且非空");
             }
             String mid = line.getMId().id();
             if (mid.getBytes(StandardCharsets.UTF_8).length > 255) {
                 log.warn("远端 SDP MID 超过扩展字段可表示长度");
                 throw new IllegalArgumentException("MID 的 UTF-8 长度不能超过 255 字节");
             }
             Set<String> extensionUris = new HashSet<>();
             for (ExtMap extension : line.getExtMap().values()) {
                 if (!extensionUris.add(extension.value() + " " + extension.attributes())) {
                     log.warn("远端 SDP 重复声明扩展 URI，mid:{}", mid);
                     throw new IllegalArgumentException("同一媒体行不能重复声明相同扩展");
                 }
             }
             mids.add(mid);
             if (type == RTCSdpType.ANSWER && mids.size() <= localSessionDescription.getMediaDescriptions().size()) {
                 MediaDescription offered = localSessionDescription.getMediaDescriptions().get(mids.size() - 1);
                 validateAnswerDirection(offered, line);
                 for (ExtMap extension : line.getExtMap().values()) {
                     ExtMap local = offered.getExtMap().get(extension.key());
                     if (local == null || !local.value().equals(extension.value())
                             || !local.attributes().equals(extension.attributes())
                             || (extension.allowsSending(line.getMediaDirection()) && !local.allowsReceiving(offered.getMediaDirection()))
                             || (extension.allowsReceiving(line.getMediaDirection()) && !local.allowsSending(offered.getMediaDirection()))) {
                         log.warn("Answer 扩展超出 Offer 范围，mid:{}, id:{}", mid, extension.key());
                         throw new IllegalArgumentException("Answer 扩展必须符合 Offer 的 ID、URI、参数和方向");
                     }
                 }
             }
             MediaLineInfo previous = mediaLineInfoMap.get(mid);
             if (previous != null && previous.getMediaInfoType() != line.getInfo().type()) {
                 log.warn("远端试图改变已有媒体行类型，mid:{}", mid);
                 throw new IllegalArgumentException("不能改变已有MID的媒体类型");
             }
             MediaDirectionType direction = line.getMediaDirection() == null
                     ? MediaDirectionType.SENDRECV : line.getMediaDirection().type();
             if (line.getInfo().port() != 0
                     && (direction == MediaDirectionType.SENDONLY || direction == MediaDirectionType.SENDRECV)) {
                 for (Long ssrc : line.getSsrcMap().keySet()) {
                     if (ssrc < 0 || ssrc > 0xFFFFFFFFL || !ssrcs.add(ssrc)) {
                         log.warn("远端媒体SSRC越界或被多条轨道复用，mid:{}, ssrc:{}", mid, ssrc);
                         throw new IllegalArgumentException("媒体SSRC必须有效且不跨轨道重复");
                     }
                 }
             }
         }
         boolean hasIce = remote.getMediaDescriptions().stream().anyMatch(line -> line.getIceInfo() != null
                 && line.getIceInfo().getUfrag() != null && line.getIceInfo().getPwd() != null);
         if (!hasIce && localIceInfo.getRemoteIceInfo() == null) {
             log.warn("初始远端SDP缺少有效ICE参数");
             throw new IllegalArgumentException("初始协商必须提供ICE参数");
         }
         List<String> expected = type == RTCSdpType.ANSWER
                 ? localSessionDescription.getMediaDescriptions().stream().map(line -> line.getMId().id()).toList()
                 : negotiatedMids;
         if (mids.isEmpty() || mids.size() < expected.size()
                 || !mids.subList(0, expected.size()).equals(expected)
                 || (type == RTCSdpType.ANSWER && mids.size() != expected.size())) {
             log.warn("远端SDP删除、重排或额外应答媒体行，type:{}, expected:{}, actual:{}", type, expected, mids);
             throw new IllegalArgumentException("媒体行必须保持已协商顺序");
         }
     }

     /**
      * 校验 Answer 不能扩大本地 Offer 的发送或接收方向。
      * @param offered 本轮本地 Offer 媒体行
      * @param answered 远端 Answer 对应媒体行
      * @throws IllegalArgumentException Answer 方向超出 Offer 时抛出
      */
     private void validateAnswerDirection(MediaDescription offered, MediaDescription answered) {
         MediaDirectionType local = offered.getMediaDirection().type();
         MediaDirectionType remote = answered.getMediaDirection() == null
                 ? MediaDirectionType.SENDRECV : answered.getMediaDirection().type();
         boolean remoteSends = remote == MediaDirectionType.SENDONLY || remote == MediaDirectionType.SENDRECV;
         boolean remoteReceives = remote == MediaDirectionType.RECVONLY || remote == MediaDirectionType.SENDRECV;
         boolean localSends = local == MediaDirectionType.SENDONLY || local == MediaDirectionType.SENDRECV;
         boolean localReceives = local == MediaDirectionType.RECVONLY || local == MediaDirectionType.SENDRECV;
         if (answered.getInfo().port() != 0 && ((remoteSends && !localReceives) || (remoteReceives && !localSends))) {
             log.warn("Answer方向超出Offer，mid:{}, offered:{}, answered:{}", offered.getMId().id(), local, remote);
             throw new IllegalArgumentException("Answer方向超出Offer允许范围");
         }
     }

     /**
      * 保存本轮远端描述并更新 ICE 参数及媒体发布、订阅关系，只在完整媒体行更新后回调。
      * @param remote 已校验并应用的远端描述
      */
     private void commitRemoteDescription(SessionDescription remote) {
         this.remoteSessionDescription = remote;
         negotiatedMids = remote.getMediaDescriptions().stream().map(line -> line.getMId().id()).toList();
         // BUNDLE 中被拒绝的首行可能不携带 ICE，优先采用仍有完整凭据的媒体行。
         remote.getMediaDescriptions().stream().map(MediaDescription::getIceInfo)
                 .filter(Objects::nonNull).filter(ice -> ice.getUfrag() != null && ice.getPwd() != null)
                 .findFirst().ifPresent(localIceInfo::setRemoteIceInfo);
         webrtcProcessorEvent.onIceInfo(localIceInfo.getLocalIceInfo(), localIceInfo.getRemoteIceInfo());
         webrtcProcessorEvent.onRemoteMediaLinesParsed(this);
     }

     /**
      * 合并会话级与媒体级的混合扩展格式声明。
      * @param session 所属 SDP
      * @param media 媒体行
      * @return 任一层级明确声明时为 true
      */
     private static boolean allowsMixed(SessionDescription session, MediaDescription media) {
         return media.isExtMapAllowMixed()
                 || (session.getExtMapAllowMixed() != null && session.getExtMapAllowMixed().value());
     }

     /**
      * 按本轮 Offer 和 Answer 的交集确认上下行格式，双方均可发起协商。
      * @param peer 已验证的远端描述
      */
     private void applyNegotiatedFormats(SessionDescription peer) {
         // 已校验 MID 顺序，按 MID 查找可兼容尚未加入本轮协商的本地媒体行。
         Map<String, MediaDescription> remoteLines = new LinkedHashMap<>();
         peer.getMediaDescriptions().forEach(media -> remoteLines.put(media.getMId().id(), media));
         for (MediaDescription localLine : localSessionDescription.getMediaDescriptions()) {
             MediaLineInfo line = mediaLineInfoMap.get(localLine.getMId().id());
             if (line == null) {
                 continue;
             }
             // 整体清空旧结果，避免拒绝、停用或删除格式后继续发送。
             line.setAcceptedSendPayloads(Map.of());
             line.setAcceptedSendExtensions(new ExtensionManager());
             line.setExtMapAllowMixed(false);
             MediaDescription remote = remoteLines.get(line.getMid());
             if (remote == null || remote.getInfo().port() == 0
                     || remote.getInfo().type() != localLine.getInfo().type()) {
                 continue;
             }
             // 同一媒体行只创建一份不可变格式表，收发方向分别判断是否启用。
             Map<Integer, NegotiatedRtpPayload> formats = confirmedFormats(localLine, remote);
             if (line.getReadInfo() != null) {
                 line.getReadInfo().setNegotiatedPayloads(formats);
             }
             if (line.getSendInfo() == null || !line.isSendOnly()) {
                 continue;
             }
             MediaDirectionType direction = remote.getMediaDirection() == null
                     ? MediaDirectionType.SENDRECV : remote.getMediaDirection().type();
             MediaDirectionType localDirection = localLine.getMediaDirection().type();
             if ((localDirection != MediaDirectionType.SENDONLY && localDirection != MediaDirectionType.SENDRECV)
                     || (direction != MediaDirectionType.RECVONLY
                     && direction != MediaDirectionType.SENDRECV)) {
                 log.debug("下行媒体行未获准发送，mid:{}", line.getMid());
                 continue;
             }
             line.setExtMapAllowMixed(allowsMixed(localSessionDescription, localLine) && allowsMixed(peer, remote));
             line.setAcceptedSendPayloads(formats);
             remote.getExtMap().forEach((id, extension) -> {
                 // Answer 仅确认本轮提供且允许下行发送的 URI、ID 与方向。
                 ExtMap local = localLine.getExtMap().get(id);
                 if (id >= 1 && id <= 255 && local != null && local.value().equals(extension.value())
                         && local.allowsSending(localLine.getMediaDirection()) && extension.allowsReceiving(remote.getMediaDirection())
                         && local.attributes().equals(extension.attributes())) {
                     resolveRemoteExtensionType(extension, line.getMediaInfoType()).ifPresent(type ->
                             line.getAcceptedSendExtensions().put(new Extension(id, type, line.getMediaInfoType())));
                 }
             });
         }
     }

     /**
      * 只转换双方确认且格式一致的载荷，保留远端媒体行的格式顺序。
      * @param local 本地媒体行
      * @param remote 远端相同 MID 的媒体行
      * @return 按 PT 索引的只读协商结果
      */
     private Map<Integer, NegotiatedRtpPayload> confirmedFormats(MediaDescription local, MediaDescription remote) {
         // 保持统一 PT 的严格校验，先求交集再检查关联，避免依赖 SDP 中的声明顺序。
         Map<Integer, RtpPayload> accepted = new LinkedHashMap<>(remote.getRtpPayloads());
         accepted.entrySet().removeIf(entry -> entry.getValue().getEncodingName() == null
                 || !entry.getValue().hasSameFormat(local.getRtpPayloads().get(entry.getKey())));
         removeUnboundPayloads(accepted);
         Map<Integer, NegotiatedRtpPayload> formats = new LinkedHashMap<>();
         accepted.forEach((pt, payload) -> formats.put(pt, NegotiatedRtpPayload.from(payload)));
         return java.util.Collections.unmodifiableMap(formats);
     }

     /**
      * 清除本媒体行缺少主编码的 RTX 和 RED，不修改原始 SDP 属性。
      * @param payloads 已求交集的可变 PT 表
      */
     private static void removeUnboundPayloads(Map<Integer, RtpPayload> payloads) {
         // 仅删除关联载荷，主载荷索引在整个检查期间保持稳定。
         payloads.values().removeIf(payload -> {
             FmtpAttributes fmtp = payload.getFmtp();
             if (payload.role() == PayloadRole.RTX) {
                 return fmtp == null || fmtp.getAssociatedPayloadType() == null
                         || !hasPrimary(payloads.get(fmtp.getAssociatedPayloadType()), payload);
             }
             if (payload.role() == PayloadRole.RED) {
                 return fmtp == null || fmtp.getRedPayloadTypes().isEmpty()
                         || fmtp.getRedPayloadTypes().stream().anyMatch(pt -> !hasPrimary(payloads.get(pt), payload));
             }
             return false;
         });
     }

     /**
      * 校验关联指向同一时钟的主编码，拒绝自引用及嵌套重传。
      * @param primary 主载荷，未确认时为空
      * @param associated 关联载荷
      * @return 主编码是否可用
      */
     private static boolean hasPrimary(RtpPayload primary, RtpPayload associated) {
         return primary != null && primary.role() == PayloadRole.PRIMARY
                 && primary.getClockRate() == associated.getClockRate();
     }

     /**
      * 设置远程的会话描述。
      * 该方法将远程会话描述(SessionDescription)解析并更新当前会话的相关信息，例如远程的ICE信息、
      * 媒体描述等，同时触发对应的事件回调以通知处理模块完成进一步的操作。
      *
      * @param remoteSessionDescription 远程会话描述对象，包含多个媒体流和其配置的详细信息，
      *                                 例如ICE信息、媒体行信息等。
      * @throws IllegalArgumentException 媒体行身份、顺序或参数非法时抛出
      * @throws IllegalStateException 无法生成有效应答时抛出
      */
     public void setRemoteDescription(SessionDescription remoteSessionDescription) {
         setRemoteDescription(new RTCSessionDescriptionInit(RTCSdpType.OFFER,
                 sessionDescriptionToWebrtcStr(remoteSessionDescription)));

     }


     /**
      * 设置本地会话描述。
      * 此方法会处理传入的本地会话描述并更新相应的媒体流信息。
      *
      * @param localSessionDescription 传入的本地会话描述对象。包含了媒体描述信息，
      *                                用于更新媒体行的发送格式，不改变消费者版本持有的 SSRC。
      */
     public void setLocalDescription(SessionDescription localSessionDescription) {
         this.localSessionDescription = localSessionDescription;
         // 下行 SSRC 属于消费者版本，不能被 inactive Answer 中的空 SSRC 覆盖。
         for (MediaDescription description : localSessionDescription.getMediaDescriptions()) {
             MediaLineInfo line = mediaLineInfoMap.get(description.getMId().id());
             if (line != null && line.getSendInfo() != null) {
                 line.getSendInfo().setRtpPayloads(description.getRtpPayloads());
             }
         }
     }

     public RTCSessionDescriptionInit createOffer() throws Exception {
         SessionDescription localSessionDescription = createLocalSessionDescription();
         setLocalDescription(localSessionDescription);
         return new RTCSessionDescriptionInit(RTCSdpType.OFFER, sessionDescriptionToWebrtcStr(this.localSessionDescription));
     }

     /**
      * 按媒体行顺序生成 WebRTC SDP 文本。
      * @param offer 待发送的本地会话描述
      * @return 包含各媒体行格式参数的 SDP 文本
      */
     public static String sessionDescriptionToWebrtcStr(SessionDescription offer) {
         StringBuilder sb = new StringBuilder();
         Version version = offer.getVersion();
         sb.append(String.format("v=%d", version.version())).append("\r\n");
         Origin origin = offer.getOrigin();
         sb.append(String.format("o=%s %s %d %s %s %s", origin.username(), origin.sessionId(), origin.sessionVersion(), origin.networkType(), origin.addressType(), origin.unicastAddress())).append("\r\n");
         SessionName sessionName = offer.getSessionName();
         sb.append(String.format("s=%s", sessionName.value())).append("\r\n");
         Timing timing = offer.getTiming();
         sb.append(String.format("t=%d %d", timing.startTime(), timing.endTime())).append("\r\n");
         sb.append("a=ice-lite").append("\r\n");
         Bundle bundle = offer.getBundle();
         if (!bundle.getMid().isEmpty()) {
             sb.append(String.format("a=group:BUNDLE %s", String.join(" ", bundle.getMid()))).append("\r\n");
         }
         ExtMapAllowMixed extMapAllowMixed = offer.getExtMapAllowMixed();
         if (extMapAllowMixed != null && extMapAllowMixed.value()) {
             sb.append("a=extmap-allow-mixed").append("\r\n");
         }
         MSid mSid = offer.getMSid();
         sb.append(String.format("a=msid-semantic: %s %s", mSid.type().value, mSid.getSDPLine())).append("\r\n");
         for (MediaDescription mediaVideoDescription : offer.getMediaDescriptions()) {
             Info info = mediaVideoDescription.getInfo();
             Map<Integer, RtpPayload> rtpPayloads = mediaVideoDescription.getRtpPayloads();
             sb.append(String.format("m=%s %d %s", info.type().value, info.port(), info.transportType().value));
             for (Integer i : rtpPayloads.keySet()) {
                 sb.append(" ").append(i);
             }
             sb.append("\r\n");

             //网络连接信息
             Connection connection = mediaVideoDescription.getConnection();
             sb.append(String.format("c=%s %s %s", connection.netType().value, connection.ipVerType().value, connection.address())).append("\r\n");

             //RTCP连接信息
             RtcpConnection rtcpConnection = mediaVideoDescription.getRtcpConnection();
             sb.append(String.format("a=rtcp:%d %s %s %s", rtcpConnection.port(), rtcpConnection.netType().value, rtcpConnection.ipVerType().value, rtcpConnection.address())).append("\r\n");

             //ICE信息
             IceInfo iceInfo = mediaVideoDescription.getIceInfo();
             sb.append(String.format("a=ice-ufrag:%s", iceInfo.getUfrag())).append("\r\n");
             sb.append(String.format("a=ice-pwd:%s", iceInfo.getPwd())).append("\r\n");
             sb.append(String.format("a=ice-options:%s", iceInfo.getOptions())).append("\r\n");

             //证书信息
             Fingerprint fingerprint = mediaVideoDescription.getFingerprint();
             sb.append(String.format("a=fingerprint:%s %s", fingerprint.type().value, fingerprint.finger())).append("\r\n");
             sb.append(String.format("a=setup:%s", mediaVideoDescription.getSetup().type().value)).append("\r\n");
             sb.append(String.format("a=mid:%s", mediaVideoDescription.getMId().id())).append("\r\n");

             if (mediaVideoDescription.isExtMapAllowMixed()) {
                 sb.append("a=extmap-allow-mixed\r\n");
             }
             mediaVideoDescription.getExtMap().forEach((key, value) -> {
                 sb.append("a=extmap:").append(key);
                 if (value.direction() != null) {
                     sb.append("/").append(value.direction().value);
                 }
                 sb.append(" ").append(value.value());
                 if (!value.attributes().isEmpty()) {
                     sb.append(" ").append(value.attributes());
                 }
                 sb.append("\r\n");
             });


             sb.append(String.format("a=%s", mediaVideoDescription.getMediaDirection().type().value)).append("\r\n");
             String msid = null;
             if (mediaVideoDescription.getMsid() != null) {
                 msid = String.format("stream%s track-%s", mediaVideoDescription.getMId().id(), mediaVideoDescription.getMId().id());
                 sb.append("a=msid:").append(msid).append("\r\n");
             }
             if (mediaVideoDescription.getRtcpMux() != null && mediaVideoDescription.getRtcpMux().enabled()) {
                 sb.append("a=rtcp-mux").append("\r\n");
             }
             sb.append(CacheModel.getLocalCandidate().toSdpStr()).append("\r\n");

             StringBuilder mediaSb = new StringBuilder();
             for (RtpPayload rtpPayload : rtpPayloads.values()) {
                 mediaSb.append("a=rtpmap:")
                         .append(rtpPayload.getPayloadType())
                         .append(" ")
                         .append(rtpPayload.getEncodingName())
                         .append("/")
                         .append(rtpPayload.getClockRate());

                 if (rtpPayload.getChannels() != null) {
                     mediaSb.append("/").append(rtpPayload.getChannels());
                 }

                 mediaSb.append("\r\n");

//                mediaSb.append(String.format("a=rtpmap:%d %s/%d", rtpPayload.getPayloadType(), rtpPayload.getEncodingName(), rtpPayload.getClockRate())).append("\r\n");
                 if (rtpPayload.getRtcpFeedbacks() != null) {
                     for (RtcpFeedback rtcpFeedback : rtpPayload.getRtcpFeedbacks()) {
                         mediaSb.append("a=rtcp-fb:").append(rtpPayload.getPayloadType());
                         if (rtcpFeedback.getRtcpFeedbackType() != null) {
                             mediaSb.append(" ").append(rtcpFeedback.getRtcpFeedbackType().value);
                         }
                         if (rtcpFeedback.getRtcpFeedbackParam() != null) {
                             mediaSb.append(" ").append(rtcpFeedback.getRtcpFeedbackParam().value);
                         }
                         mediaSb.append("\r\n");
                     }
                 }

                 if (rtpPayload.getFmtp() != null) {
                     // 每个 PT 仅生成一条 fmtp，保留 RED 顺序和 RTX 的附加参数。
                     String parameters = rtpPayload.getFmtp().formatParameters();
                     if (!parameters.isEmpty()) {
                         mediaSb.append("a=fmtp:").append(rtpPayload.getPayloadType())
                                 .append(" ").append(parameters).append("\r\n");
                     }
                 }
             }

             sb.append(mediaSb);


             List<SsrcGroup> ssrcGroups = mediaVideoDescription.getSsrcGroups();
             for (SsrcGroup ssrcGroup : ssrcGroups) {
                 sb.append("a=ssrc-group:").append(ssrcGroup.getSsrcGroupType().value);
                 for (Long l : ssrcGroup.getSsrcList()) {
                     sb.append(" ").append(l);
                 }
                 sb.append("\r\n");
             }
             for (SSRC ssrc : mediaVideoDescription.getSsrcMap().values()) {
                 sb.append(String.format("a=ssrc:%d cname:%s", ssrc.getSsrc(), ssrc.getCname())).append("\r\n");
                 if (ssrc.getStreamId() != null) {
                     sb.append(String.format("a=ssrc:%d msid:%s", ssrc.getSsrc(), msid)).append("\r\n");
                 }
             }
         }
         return sb.toString();
     }

     @Override
     public InboundMediaContext getInboundMediaContext() {
         return this.webrtcSDPInboundMediaContext;
     }

     @Override
     public OutboundMediaContext getOutboundMediaContext() {
         return this.webrtcSDPOutboundMediaContext;
     }


     /**
      * 定义用于处理 WebRTC 接收和发送处理器操作的事件接口。
      * 提供添加和移除接收处理器及发送处理器的方法。
      * 此接口主要用于实现对 WebRTC 处理器的动态管理。
      *
      * @author xinglan-du
      * @version 1.0
      * @since 2025/11/10 21:14
      */
     public interface IWebrtcProcessorEvent {

         /**
          * 处理 WebRTC 回答 (Answer) 的方法。
          *
          * @param answer 表示 WebRTC 会话描述信息的对象，包含会话描述类型和 SDP 信息。
          */
         void onAnswer(RTCSessionDescriptionInit answer);

         void onRemoteMediaLinesParsed(MediaContext mediaContext);


         /**
          * 此方法用于处理本地和远端的 ICE 信息。
          *
          * @param localIceInfo  本地的 ICE 信息，包括 ufrag、pwd 和其他可选数据。
          * @param remoteIceInfo 远端的 ICE 信息，包括 ufrag、pwd 和其他可选数据。
          */
         void onIceInfo(IceInfo localIceInfo, IceInfo remoteIceInfo);

         void onSendOffer(RTCSessionDescriptionInit offer);
     }

     public class WebrtcSDPInboundMediaContext implements InboundMediaContext {

         @Override
         public Collection<InboundMediaContext.InboundMediaLineContext> getInboundMediaLines() {
             return mediaLineInfoMap.values().stream().filter(line -> line.isReadOnly()
                             && line.getReadInfo() != null && !line.getReadInfo().getSsrcMap().isEmpty())
                     .map(MediaLineInfo::getInboundContext)
                     .collect(Collectors.toSet());
         }


     }


     public class WebrtcSDPOutboundMediaContext implements OutboundMediaContext {

         /**
          * 创建订阅媒体行，按适用媒体类型配置默认扩展并请求协商。
          * @param mediaInfoType 订阅媒体类型
          * @param info 下行 SSRC 和载荷参数
          * @return 新建媒体行的 MID
          */
         @Override
         public @NonNull String addSendMediaLineInfo(MediaInfoType mediaInfoType, MediaLineInfo.Info info) {
             MediaLineInfo mediaLineInfo;
             synchronized (lock) {
                 mediaLineInfo = new MediaLineInfo(mediaInfoType, getMid(), true, false);
                 addDefaultExtensions(mediaLineInfo);

                 mediaLineInfo.setSendInfo(info);
                 mediaLineInfoMap.put(mediaLineInfo.getMid(), mediaLineInfo);
                 isUpdateMediaLine = true;
                 sendOffer();
             }
             return mediaLineInfo.getMid();
         }

         /**
          * 复用同一源轨道停用后的下行 MID，已被远端拒绝的媒体行不复用。
          * @param mediaInfoType 媒体类型
          * @param info 新消费者的下行参数
          * @param sourceSessionId 源会话标识
          * @param sourceMid 源轨道 MID
          * @return 下行媒体行 MID
          */
         @Override
         public String addSendMediaLineInfo(MediaInfoType mediaInfoType, MediaLineInfo.Info info,
                                            String sourceSessionId, String sourceMid) {
             synchronized (lock) {
                 SourceTrack key = new SourceTrack(sourceSessionId, sourceMid);
                 String previousMid = sourceTrackMids.get(key);
                 MediaLineInfo previous = mediaLineInfoMap.get(previousMid);
                 if (previous != null && !previous.isSendOnly() && !previous.isRejected()) {
                     previous.setSendInfo(info);
                     previous.setSendOnly(true);
                     previous.setAcceptedSendPayloads(Map.of());
                     previous.setAcceptedSendExtensions(new ExtensionManager());
                     isUpdateMediaLine = true;
                     sendOffer();
                     return previousMid;
                 }
                 String mid = addSendMediaLineInfo(mediaInfoType, info);
                 sourceTrackMids.put(key, mid);
                 return mid;
             }
         }

         /**
          * 停止一个消费者版本并请求协商，保留已出现的媒体行。
          * @param mid 下行 MID
          * @param expectedSsrc 关闭版本的 SSRC
          */
         @Override
         public void stopSendMediaLine(String mid, long expectedSsrc) {
             synchronized (lock) {
                 MediaLineInfo line = mediaLineInfoMap.get(mid);
                 if (line == null || !line.isSendOnly() || line.getSendInfo() == null
                         || !line.getSendInfo().getSsrcMap().containsKey(expectedSsrc)) {
                     return;
                 }
                 // 先撤销发送许可，排队的 RTP 不能等到 Answer 后才停止。
                 line.setSendOnly(false);
                 line.setSendInfo(null);
                 line.setAcceptedSendPayloads(Map.of());
                 line.setAcceptedSendExtensions(new ExtensionManager());
                 isUpdateMediaLine = true;
                 sendOffer();
             }
         }

         @Override
         public OutboundMediaContext.@Nullable OutboundMediaLineContext getMediaLineContext(String mid) {
             return mediaLineInfoMap.get(mid).getOutboundContext();
         }

         /** @return 本地 Offer 声明的混合扩展格式能力；实际发送读取媒体行的确认结果 */
         @Override
         public boolean isExtMapAllowMixed() {
             return extMapAllowMixed.value();
         }
     }
 }
