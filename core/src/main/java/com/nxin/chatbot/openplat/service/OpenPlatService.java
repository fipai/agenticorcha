package com.nxin.chatbot.openplat.service;

/**
 * 农信公众平台服务封装
 *
 * @author slj 2023-6-6
 */
public interface OpenPlatService {

    /**
     * 获取鉴权token
     *
     * https://openplat.znt.com.cn/api/auth/token
     *
     * 参数名称	必选	类型	描述
     * appId	是	string	应用唯一标识，应用审核通过后获得
     * appSecret	是	string	应用密钥，应用审核通过后获得
     *
     * {
     *   "code": 0,
     *   "data": {
     *     "token": "eyJ0eXAiOiJKV1QiLCJhbGciOiJIUzI1NiJ9.eyJrZXkiOiJ0cHg1MDEwYmQ4MGNwMTVzOWJzNG1uYzEwMDdxd2xyOCIsImV4cCI6MTY3MTMyODE5Mn0.PpKfRmDENzECoY4fHVS2yTTUChrhqUeEODWDEa1lRBo"
     *   },
     *   "message": "服务请求成功"
     * }
     * @return 返回
     */
    String getAuthToken();


}
