package com.nxin.agenticorcha.console.integration.fip;

import com.nxin.agenticorcha.console.common.principal.UserPrincipal;

public record FipEnv(int userId, int enterpriseId, int groupId, int pigFarmId) {

    public static FipEnv from(UserPrincipal principal) {
        return new FipEnv(
                Integer.parseInt(principal.userId()),
                Integer.parseInt(principal.tenantId()),
                0,
                0);
    }
}
