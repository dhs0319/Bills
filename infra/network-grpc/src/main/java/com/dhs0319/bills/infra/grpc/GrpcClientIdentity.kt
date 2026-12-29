package com.dhs0319.bills.infra.grpc

import com.dhs0319.bills.core.common.AuthSession
import com.dhs0319.bills.infra.network.BiliRestProfile
import com.dhs0319.bills.infra.network.appProfile

/**
 * 单次 gRPC 请求使用的客户端身份。
 *
 * [Account] 跟随当前会话平台；[AndroidPhone] 仅覆盖客户端标识与元数据，
 * 账号、令牌、地区、票据和鉴权失败复核仍来自原会话。
 */
enum class GrpcClientIdentity {
    Account,
    AndroidPhone;

    fun profile(session: AuthSession): BiliRestProfile =
        if (this == AndroidPhone) BiliRestProfile.APP else session.appProfile
}
