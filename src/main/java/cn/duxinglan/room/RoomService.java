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
 package cn.duxinglan.room;

 import cn.duxinglan.media.core.MediaSession;
 import cn.duxinglan.media.core.endpoint.Endpoint;
 import cn.duxinglan.media.impl.DefaultRouter;
 import lombok.extern.slf4j.Slf4j;

 import java.util.concurrent.CopyOnWriteArrayList;
 import java.util.List;


 /** 管理房间端点集合及端点之间的媒体发布、订阅和转发关系。 */
 @Slf4j
 public class RoomService {

     private static volatile RoomService instance;

     /** 跨信令线程访问的端点集合。 */
     private final List<Endpoint> endpointList = new CopyOnWriteArrayList<>();

     private final DefaultRouter defaultRouter;

     private RoomService() {
         this.defaultRouter = new DefaultRouter();
     }


     public static RoomService getInstance() {
         if (instance == null) {
             synchronized (RoomService.class) {
                 if (instance == null) {
                     instance = new RoomService();
                 }
             }
         }
         return instance;
     }

     public void addEndpoint(Endpoint endpoint) {
         endpointList.add(endpoint);
         MediaSession mediaSession = endpoint.getMediaSession();
         mediaSession.addRouter(defaultRouter);
     }

     /**
      * 移除端点及其全部媒体转发绑定，实际会话清理由端点关闭负责。
      * @param endpoint 已关闭端点
      */
     public void removeEndpoint(Endpoint endpoint) {
         endpointList.remove(endpoint);
         defaultRouter.removeSession(endpoint.getMediaSession().getSessionId());
     }



 }
