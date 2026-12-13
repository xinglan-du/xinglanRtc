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
package cn.duxinglan.sdp.parse.session;

import cn.duxinglan.sdp.entity.SessionDescription;
import cn.duxinglan.sdp.parse.SdpAttribute;
import cn.duxinglan.sdp.parse.session.parser.ExtMapAllowMixedExpandParser;
import cn.duxinglan.sdp.parse.session.parser.GroupExpandParser;
import cn.duxinglan.sdp.parse.session.parser.MSidExpandParser;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** 按属性名分派会话级 SDP 属性。 */
public class SessionExpandParser extends SessionLineParser {


    private static final Map<String, SessionLineParser> parsers = new ConcurrentHashMap<>();

    static {
        addParser(new GroupExpandParser());
        addParser(new ExtMapAllowMixedExpandParser());
        addParser(new MSidExpandParser());
    }

    public static void addParser(SessionLineParser sessionLineParser) {
        parsers.put(sessionLineParser.getLineStartWith(), sessionLineParser);
    }

    public static final String KEY = "a=";


    @Override
    public String getLineStartWith() {
        return KEY;
    }

    /**
     * 将会话级属性交给对应的子解析器。
     * @param sessionDescription 接收解析结果的会话描述
     * @param key SDP 行前缀
     * @param value 去掉前缀的属性内容
     * @return 未注册时返回 false，否则返回子解析器的处理结果
     */
    @Override
    protected boolean parse(SessionDescription sessionDescription, String key, String value) {
        SdpAttribute attribute = SdpAttribute.parse(value);
        SessionLineParser parser = parsers.get(attribute.key());
        if (parser == null) {
            return false;
        }
        // 属性已注册并不代表内容有效，保留子解析器的校验结果。
        return parser.onParse(sessionDescription, attribute.key(), attribute.value());
    }
}
