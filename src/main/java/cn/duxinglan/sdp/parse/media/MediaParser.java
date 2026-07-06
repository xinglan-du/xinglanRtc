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
import cn.duxinglan.sdp.parse.media.parser.ConnectionLineParser;
import cn.duxinglan.sdp.parse.media.parser.MediaInfoLineParser;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

 /**
  * MediaParser 类负责解析媒体描述 (MediaDescription) 对象中的 SDP 行。
  * 通过维护一组 MediaLineParser 解析器，该类能够根据 SDP 行的前缀标识符，
  * 调用对应的解析器对特定的行内容进行解析并填充到 MediaDescription 中。
  *
  * 主要功能包括：
  * 1. 注册新的行解析器。
  * 2. 根据输入行的前缀标识符调用对应的解析器。
  * 3. 提供统一的接口解析 SDP 行，从而更新媒体描述对象。
  *
  * 该类主要是静态工具类，不需要实例化。
  */
 public class MediaParser {

     /**
      * 存储并维护一组用于解析 SDP 行的解析器映射关系。
      *
      * 该映射的键为 SDP 行的前缀标识符（例如 "m=" 或 "a="），值为对应的解析器实例。
      * 使用线程安全的 ConcurrentHashMap 确保在高并发场景下解析工作的稳定性。
      *
      * 主要用途：
      * - 注册新的 SDP 行解析器。
      * - 根据 SDP 行的前缀标识符快速找到相应的解析器。
      */
    private static final Map<String, MediaLineParser> parsers = new ConcurrentHashMap<>();


    static {
        addParser(new MediaInfoLineParser());
        addParser(new ConnectionLineParser());
        addParser(new MediaExpandParser());

    }

     /**
      * 注册一个新的 SDP 行解析器到解析器映射中。
      *
      * 该方法会将传入的解析器支持的所有 SDP 行起始标识符与该解析器进行绑定，
      * 从而确保能够根据 SDP 行的前缀快速找到对应的解析器实例。
      *
      * @param mediaLineParser 表示需要注册的 SDP 行解析器实例，用于处理特定前缀标识符的 SDP 行
      */
    public static void addParser(MediaLineParser mediaLineParser) {
        for (String s : mediaLineParser.getLineStartWith()) {
            parsers.put(s, mediaLineParser);
        }
    }

     /**
      * 解析给定的 SDP 行并更新指定的媒体描述对象。
      * 根据 SDP 行的前缀标识符找到对应的解析器，并调用其解析逻辑。
      *
      * @param mediaDescription 表示会话描述的对象，用于存储或更新解析后的 SDP 信息
      * @param line 表示需要解析的 SDP 行，包含前缀标识符和相关数据内容
      * @return 如果成功找到对应的解析器并解析成功，返回 true；否则返回 false
      */
    public static boolean parse(MediaDescription mediaDescription, String line) {
        MediaLineParser parser = parsers.get(line.substring(0, 2));
        if (parser == null) {
            return false;
        }
        return parser.onParse(mediaDescription, line);
    }
}
