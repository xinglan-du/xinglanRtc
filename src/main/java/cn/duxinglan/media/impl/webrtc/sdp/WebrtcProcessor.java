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
 import cn.duxinglan.sdp.entity.rtp.RtcpFeedback;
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
      * 媒体描述规格映射表，用于保存 WebRTC 中的媒体描述信息，按 `mid` 键值映射。
      * 每个主键 `mid` 对应一个唯一的字符串标识。其值是一个内部嵌套的映射表，进一步通过
      * 长整型键值（通常是同步源标识符 SSRC 的值）与具体的 {@link MediaLineInfo} 实例相关联。
      * <p>
      * 主要用途：
      * 1. 管理与维护发送端和接收端的 WebRTC 媒体描述信息。
      * 2. 建立基于 MID（媒体标识符）和特定 SSRC（同步源标识符）的多级映射关系。
      * 3. 用于快速检索、注册和删除与 MID 和 SSRC 相关联的媒体描述信息。
      * <p>
      * 数据结构：
      * - 外层 Map 的键是媒体标识符（`mid`），表示媒体处理器的唯一标识。
      * - 内层 Map 的键是与媒体描述相关联的 SSRC（同步源标识符）。
      * - 内层 Map 的值是表示媒体描述具体配置的实例 {@link MediaLineInfo}。
      * <p>
      * 典型应用场景示例：
      * - 通过 MID 和 SSRC 标识一个 WebRTC 媒体发送端或接收端的描述。
      * - 同时记录视频流、音频流及其对应的重传流等信息，支持多媒体流配置。
      * <p>
      * 线程安全性：
      * 该字段使用 `LinkedHashMap` 实现，同时其线程安全性需由调用者在并发操作场景下额外保证。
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

     /**
      * 表示远端的会话描述信息。
      * 该变量用于存储远端传递的会话描述(Session Description Protocol, SDP)，
      * 其内容中包含了连接协商过程中必要的信息，如媒体类型、编码格式、网络地址等。
      * 这个会话描述通常在 WebRTC 的信令流程中由对等方发送，用于设置或更新 WebRTC 连接的远程会话配置。
      */
     private SessionDescription remoteSessionDescription;


     private List<RtpPayload> videoRtpPayloads = new ArrayList<>();

     private List<RtpPayload> audioRtpPayloads = new ArrayList<>();

     private final AtomicInteger videoExtIndex = new AtomicInteger(1);

     private Map<Integer, ExtensionType> videoExtMaps = new HashMap<>();

     private boolean isSend = false;

     private boolean isUpdateMediaLine = false;

     private ExtMapAllowMixed extMapAllowMixed = WebrtcSdpDefault.defaultExtMapAllowMixed(true);

     @Getter
     private WebrtcSDPOutboundMediaContext webrtcSDPOutboundMediaContext = new WebrtcSDPOutboundMediaContext();

     @Getter
     private WebrtcSDPInboundMediaContext webrtcSDPInboundMediaContext = new WebrtcSDPInboundMediaContext();


     public WebrtcProcessor(DTLSKeyMaterial keyMaterial, IWebrtcProcessorEvent webrtcProcessorEvent) {
         this.keyMaterial = keyMaterial;
         this.webrtcProcessorEvent = webrtcProcessorEvent;
         this.localIceInfo = new LocalIceInfo();
         initRtpPayloads();
         initExtMap();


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
      * 初始化扩展映射配置。
      * <p>
      * 此方法用于配置特定的 RTP 头扩展，以支持 WebRTC 会话中所需的功能扩展。
      * 当前实现中，将传输时间偏移扩展类型（`TRANSMISSION_TIME_OFFSET_EXTENSION`）映射到视频扩展映射列表。
      * <p>
      * 功能描述：
      * - 创建或更新扩展映射，自动分配唯一的索引值。
      * - 配置 `ExtensionType.TRANSMISSION_TIME_OFFSET_EXTENSION` 的扩展参数到 `videoExtMaps` 中。
      * <p>
      * 注意事项：
      * - 此方法假定扩展索引是线程安全的，利用 `AtomicInteger` 自增方式确保索引值不重复。
      * - 需要确保扩展映射的配置结果满足 WebRTC SDP 协议的约束。
      * <p>
      * 设计用途：
      * - 此方法通常在会话初始化或扩展配置的过程中调用，用于完成视频扩展参数的预配置。
      */
     private void initExtMap() {
         videoExtMaps.put(videoExtIndex.getAndIncrement(), ExtensionType.TRANSMISSION_TIME_OFFSET_EXTENSION);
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


     public void init() {
         isSend = true;
         isUpdateMediaLine = true;
         sendOffer();
     }


     private void sendOffer() {
         synchronized (lock) {
             if (isSend && isUpdateMediaLine) {
                 try {
                     RTCSessionDescriptionInit offer = createOffer();
                     isSend = false;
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
         offer.setOrigin(WebrtcSdpDefault.defaultOrigin("-", CacheModel.getLocalAddress()));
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

     private MediaDescription createMediaDescription(MediaLineInfo mediaLineInfo) throws Exception {
         MediaDescription mediaDescription = new MediaDescription();
         mediaDescription.setInfo(WebrtcSdpDefault.defaultInfo(mediaLineInfo.getMediaInfoType()));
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
             for (Extension extMap : mediaLineInfo.getExtensions()) {
                 if (extMap.mediaInfoType() == MediaInfoType.VIDEO) {
                     mediaDescription.addExtMap(new ExtMap(extMap.extensionId(), extMap.value().getValue()));
                 }
             }
         }

         if (mediaLineInfo.getMediaInfoType() == MediaInfoType.AUDIO) {
             for (RtpPayload audioRtpPayload : audioRtpPayloads) {
                 mediaDescription.addRtpPayload(audioRtpPayload);

             }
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

     private void addWebrtcSenderProcessor(MediaLineInfo mediaLineInfo) {
         if (!mediaLineInfoMap.containsKey(mediaLineInfo.getMid())) {

             MediaInfoType mediaInfoType = mediaLineInfo.getMediaInfoType();
             if (mediaInfoType == MediaInfoType.VIDEO) {
                 for (Map.Entry<Integer, ExtensionType> integerExtensionTypeEntry : videoExtMaps.entrySet()) {
                     mediaLineInfo.addExtension(new Extension(integerExtensionTypeEntry.getKey(), integerExtensionTypeEntry.getValue(), integerExtensionTypeEntry.getValue().getInfoType()));
                 }
             } else {
                 //TODO 如果是音频需要处理音频逻辑
             }


             log.debug("添加一个sdp行");
             mediaLineInfoMap.put(mediaLineInfo.getMid(), mediaLineInfo);
         }
     }

     /**
      * 将远端 SDP 媒体行转换为接收方向的结构化媒体参数。
      *
      * @param mediaDescription 远端 SDP 媒体描述
      */
     private void addWebrtcReadProcessor(MediaDescription mediaDescription) {
         boolean isAdd = false;
         MediaInfoType type = mediaDescription.getInfo().type();
         String mId = mediaDescription.getMId().id();
         MediaLineInfo mediaLineInfo;
         //先处理当前媒体行是否存在
         if (mediaLineInfoMap.containsKey(mId)) {
             mediaLineInfo = mediaLineInfoMap.get(mId);
         } else {
             //如果是sdp创建的默认是sfu是接受者
             mediaLineInfo = new MediaLineInfo(type, mId, false, true);
             mediaLineInfoMap.put(mId, mediaLineInfo);
             isAdd = true;
         }

         //处理当前媒体行所包含的ssrc，一个媒体行就是一组ssrc的mediaSsrcInfo
         //TODO 暂时不考虑ssrc修改的问题
         Map<Long, SSRC> ssrcMap = mediaDescription.getSsrcMap();
         if (ssrcMap.isEmpty()) {
             return;
         }
         MediaLineInfo.Info readInfo = new MediaLineInfo.Info();
         readInfo.setSsrcMap(ssrcMap);
         readInfo.setRtpPayloads(mediaDescription.getRtpPayloads());
         readInfo.setSsrcGroups(mediaDescription.getSsrcGroups());
         mediaDescription.getExtMap().forEach((id, extMap) ->
                 ExtensionType.forValue(extMap.value())
                         .ifPresent(extensionType -> mediaLineInfo.addExtension(new Extension(id, extensionType, type))));
         mediaLineInfo.setReadInfo(readInfo);
         if (isAdd) {
             webrtcProcessorEvent.onAddWebrtcProducer(mediaLineInfo);
         }
     }

     /**
      * 处理远端信令，并在 Answer 到达后提交已确认的下行发送范围。
      * @param rtcSessionDescriptionInit 远端 SDP 及其信令类型
      */
     public void setRemoteDescription(RTCSessionDescriptionInit rtcSessionDescriptionInit) {
         synchronized (lock) {
             SessionDescription parse = SdpParser.parse(rtcSessionDescriptionInit.sdp());
             setRemoteDescription(parse);
             if (rtcSessionDescriptionInit.type() == RTCSdpType.OFFER) {
                 try {
                     SessionDescription answer = createLocalSessionDescription();
                     setLocalDescription(answer);
                     webrtcProcessorEvent.onAnswer(new RTCSessionDescriptionInit(RTCSdpType.ANSWER, sessionDescriptionToWebrtcStr(answer)));
                 } catch (Exception e) {
                     log.error(e.getMessage(), e);
                 }
             } else if (rtcSessionDescriptionInit.type() == RTCSdpType.ANSWER) {
                 // Answer 只确认本轮已经发出的媒体行，不让尚未协商的新 Consumer 提前发送
                 applyOutboundAnswer(parse);
                 log.debug("接收到answer:{}", rtcSessionDescriptionInit.sdp());
             }

             isSend = true;
             sendOffer();
         }


     }


     /**
      * 按本轮本地 Offer 和远端 Answer 更新下行发送范围。
      * @param answer 已解析的远端应答
      */
     private void applyOutboundAnswer(SessionDescription answer) {
         if (localSessionDescription == null) {
             log.warn("没有本地Offer，忽略下行Answer");
             return;
         }
         for (MediaDescription offered : localSessionDescription.getMediaDescriptions()) {
             MediaLineInfo line = mediaLineInfoMap.get(offered.getMId().id());
             if (line == null || line.getSendInfo() == null) {
                 continue;
             }
             // 整体替换确认结果，避免被拒绝或删除的格式、扩展在重新协商后残留。
             line.setAcceptedSendPayloads(Map.of());
             line.setAcceptedSendExtensions(new ExtensionManager());
             for (MediaDescription remote : answer.getMediaDescriptions()) {
                 if (!offered.getMId().id().equals(remote.getMId().id())) {
                     continue;
                 }
                 MediaDirectionType direction = remote.getMediaDirection() == null
                         ? MediaDirectionType.SENDRECV : remote.getMediaDirection().type();
                 if (remote.getInfo().port() == 0 || remote.getInfo().type() != offered.getInfo().type()
                         || (direction != MediaDirectionType.RECVONLY
                         && direction != MediaDirectionType.SENDRECV)) {
                     log.debug("下行媒体行未获准发送，mid:{}", line.getMid());
                     break;
                 }
                 Map<Integer, RtpPayload> accepted = new LinkedHashMap<>();
                 remote.getRtpPayloads().forEach((pt, payload) -> {
                     // Answer 不能引入本轮 Offer 未提供的 PT。
                     RtpPayload local = offered.getRtpPayloads().get(pt);
                     if (local != null && local.getEncodingName().equalsIgnoreCase(payload.getEncodingName())
                             && local.getClockRate() == payload.getClockRate()
                             && Objects.equals(local.getChannels(), payload.getChannels())
                             && Objects.equals(local.getFmtp(), payload.getFmtp())) {
                         accepted.put(pt, payload);
                     }
                 });
                 line.setAcceptedSendPayloads(Map.copyOf(accepted));
                 remote.getExtMap().forEach((id, extension) -> {
                     // 当前仅支持默认 Offer 的单字节扩展，未知 URI 和未提供的 ID 不透传。
                     ExtMap local = offered.getExtMap().get(id);
                     if (id >= 1 && id <= 14 && local != null && local.value().equals(extension.value())) {
                         ExtensionType.forValue(extension.value()).ifPresent(type ->
                                 line.getAcceptedSendExtensions().put(new Extension(id, type, line.getMediaInfoType())));
                     }
                 });
                 break;
             }
         }
     }

     /**
      * 设置远程的会话描述。
      * 该方法将远程会话描述(SessionDescription)解析并更新当前会话的相关信息，例如远程的ICE信息、
      * 媒体描述等，同时触发对应的事件回调以通知处理模块完成进一步的操作。
      *
      * @param remoteSessionDescription 远程会话描述对象，包含多个媒体流和其配置的详细信息，
      *                                 例如ICE信息、媒体行信息等。
      */
     public void setRemoteDescription(SessionDescription remoteSessionDescription) {
         this.remoteSessionDescription = remoteSessionDescription;
         this.localIceInfo.setRemoteIceInfo(remoteSessionDescription.getMediaDescriptions().getFirst().getIceInfo());
         List<MediaDescription> mediaDescriptionList = remoteSessionDescription.getMediaDescriptions();
         for (MediaDescription mediaDescription : mediaDescriptionList) {
             addWebrtcReadProcessor(mediaDescription);
         }
         webrtcProcessorEvent.onIceInfo(localIceInfo.getLocalIceInfo(), localIceInfo.getRemoteIceInfo());


         webrtcProcessorEvent.onRemoteMediaLinesParsed(this);

     }


     /**
      * 设置本地会话描述。
      * 此方法会处理传入的本地会话描述并更新相应的媒体流信息。
      *
      * @param localSessionDescription 传入的本地会话描述对象。包含了媒体描述信息，
      *                                用于更新媒体行的发送信息（如SSRC映射、RTP负载类型和SSRC组）。
      */
     public void setLocalDescription(SessionDescription localSessionDescription) {
         this.localSessionDescription = localSessionDescription;
         List<MediaDescription> mediaDescriptionList = localSessionDescription.getMediaDescriptions();
         //TODO 暂时遗留 这里应该将数据结构化 。不应该直接使用
         for (MediaDescription mediaDescription : mediaDescriptionList) {
             String mId = mediaDescription.getMId().id();
             MediaLineInfo mediaLineInfo;
             //先处理当前媒体行是否存在
             if (mediaLineInfoMap.containsKey(mId)) {
                 mediaLineInfo = mediaLineInfoMap.get(mId);
                 MediaLineInfo.Info sendInfo = mediaLineInfo.getSendInfo();
                 if (sendInfo != null) {
                     sendInfo.setSsrcMap(mediaDescription.getSsrcMap());
                     sendInfo.setRtpPayloads(mediaDescription.getRtpPayloads());
                     sendInfo.setSsrcGroups(mediaDescription.getSsrcGroups());
                 }
             }
         }
     }

     public RTCSessionDescriptionInit createOffer() throws Exception {
         SessionDescription localSessionDescription = createLocalSessionDescription();
         setLocalDescription(localSessionDescription);
         return new RTCSessionDescriptionInit(RTCSdpType.OFFER, sessionDescriptionToWebrtcStr(this.localSessionDescription));
     }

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
         if (extMapAllowMixed.value()) {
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

             mediaVideoDescription.getExtMap().forEach((key, value) -> {
                 sb.append(String.format("a=extmap:%s %s", key, value.value())).append("\r\n");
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
                     FmtpAttributes fmtp = rtpPayload.getFmtp();
                     if (fmtp.getAssociatedPayloadType() != null) {
                         if (fmtp.isCompatibleSwitch()) {
                             mediaSb.append(String.format("a=fmtp:%d %d/%d", rtpPayload.getPayloadType(), fmtp.getAssociatedPayloadType(), fmtp.getAssociatedPayloadType())).append("\r\n");
                         } else {
                             mediaSb.append(String.format("a=fmtp:%d apt=%d", rtpPayload.getPayloadType(), fmtp.getAssociatedPayloadType())).append("\r\n");
                         }
                     }
                     if (!fmtp.getParams().isEmpty()) {
                         mediaSb.append("a=fmtp:").append(rtpPayload.getPayloadType()).append(" ");
                         for (Map.Entry<String, String> stringStringEntry : fmtp.getParams().entrySet()) {
                             mediaSb.append(stringStringEntry.getKey()).append("=").append(stringStringEntry.getValue()).append(";");
                         }

                         mediaSb.deleteCharAt(mediaSb.length() - 1);

                         mediaSb.append("\r\n");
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


         void onAddWebrtcProducer(MediaLineInfo mediaInfo);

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
             return mediaLineInfoMap.values().stream().filter(MediaLineInfo::isReadOnly)
                     .map(MediaLineInfo::getInboundContext)
                     .collect(Collectors.toSet());
         }


     }


     public class WebrtcSDPOutboundMediaContext implements OutboundMediaContext {

         @Override
         public @NonNull String addSendMediaLineInfo(MediaInfoType mediaInfoType, MediaLineInfo.Info info) {
             MediaLineInfo mediaLineInfo;
             synchronized (lock) {
                 mediaLineInfo = new MediaLineInfo(mediaInfoType, getMid(), true, false);
                 if (mediaInfoType == MediaInfoType.VIDEO) {
                     for (Map.Entry<Integer, ExtensionType> integerExtensionTypeEntry : videoExtMaps.entrySet()) {
                         mediaLineInfo.addExtension(new Extension(integerExtensionTypeEntry.getKey(), integerExtensionTypeEntry.getValue(), integerExtensionTypeEntry.getValue().getInfoType()));
                     }
                 } else {
                     //TODO 如果是音频需要处理音频逻辑
                 }

                 mediaLineInfo.setSendInfo(info);
                 mediaLineInfoMap.put(mediaLineInfo.getMid(), mediaLineInfo);
                 isUpdateMediaLine = true;
                 sendOffer();
             }
             return mediaLineInfo.getMid();
         }

         @Override
         public OutboundMediaContext.@Nullable OutboundMediaLineContext getMediaLineContext(String mid) {
             return mediaLineInfoMap.get(mid).getOutboundContext();
         }

         @Override
         public boolean isExtMapAllowMixed() {
             //TODO 这个参数应该根据sdp交互进行变化的 我这里先默认必须携带
             return extMapAllowMixed.value();
         }
     }
 }
