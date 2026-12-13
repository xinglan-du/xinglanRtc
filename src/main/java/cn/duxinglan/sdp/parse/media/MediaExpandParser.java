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
package cn.duxinglan.sdp.parse.media;

import cn.duxinglan.sdp.entity.MediaDescription;
import cn.duxinglan.sdp.parse.SdpAttribute;
import cn.duxinglan.sdp.parse.media.parser.*;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** 按属性名分派媒体级 SDP 属性。 */
public class MediaExpandParser extends MediaLineParser {


    private static final Map<String, MediaLineParser> parsers = new ConcurrentHashMap<>();

    static {
        addParser(new RtcpConnectionLineParser());
        addParser(new IceInfoConnectionLineParser());
        addParser(new FingerprintLineParser());
        addParser(new SetupLineParser());
        addParser(new MIdLineParser());
        addParser(new ExtMapLineParser());
        addParser(new MediaDirectionLineParser());
        addParser(new MSidLineParser());
        addParser(new RtcpMuxLineParser());
        addParser(new RtcpRsizeLineParser());
        addParser(new RtpMapLineParser());
        addParser(new RtcpFbLineParser());
        addParser(new FmtpLineParser());
        addParser(new SsrcGroupLineParser());
        addParser(new SsrcLineParser());
        addParser(new CandidateLineParser());
    }

    public static void addParser(MediaLineParser mediaLineParser) {
        for (String s : mediaLineParser.getLineStartWith()) {
            parsers.put(s, mediaLineParser);
        }
    }

    public static final String KEY = "a=";


    @Override
    public String[] getLineStartWith() {
        return new String[]{KEY};
    }

    /**
     * 将媒体级属性交给对应的子解析器。
     * @param mediaDescription 接收解析结果的媒体描述
     * @param key SDP 行前缀
     * @param value 去掉前缀的属性内容
     * @return 未注册时返回 false，否则返回子解析器的处理结果
     */
    @Override
    protected boolean parse(MediaDescription mediaDescription, String key, String value) {
        SdpAttribute attribute = SdpAttribute.parse(value);
        MediaLineParser parser = parsers.get(attribute.key());
        if (parser == null) {
            return false;
        }
        // 属性已注册并不代表内容有效，保留子解析器的校验结果。
        return parser.onParse(mediaDescription, attribute.key(), attribute.value());
    }
}
