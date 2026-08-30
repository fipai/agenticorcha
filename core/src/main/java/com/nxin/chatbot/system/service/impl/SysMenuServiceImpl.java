package com.nxin.chatbot.system.service.impl;

import com.alibaba.fastjson2.JSONObject;
import com.google.common.collect.Lists;
import com.google.common.collect.Sets;
import com.nxin.chatbot.common.constants.QlwConstants;
import com.nxin.chatbot.common.utils.StringUtils;
import com.nxin.chatbot.system.dao.SysMenuDao;
import com.nxin.chatbot.system.domain.SysMenu;
import com.nxin.chatbot.system.entity.TreeSelect;
import com.nxin.chatbot.system.service.QlwApiService;
import com.nxin.chatbot.system.service.SysMenuService;
import com.nxin.chatbot.system.vo.MetaVo;
import com.nxin.chatbot.system.vo.QlwPermissionCheckResultVo;
import com.nxin.chatbot.system.vo.QlwPermissionMenuListVo;
import com.nxin.chatbot.system.vo.RouterVo;
import com.nxin.common.constants.Constants;
import com.nxin.common.entity.SysResult;
import org.apache.commons.collections4.CollectionUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.ObjectUtils;

import jakarta.annotation.Resource;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

import static com.nxin.common.constants.Constants.*;

@Service
public class SysMenuServiceImpl implements SysMenuService {
    private static final Logger logger = LoggerFactory.getLogger(SysMenuServiceImpl.class);
    @Resource
    private SysMenuDao sysMenuDao;

    @Resource
    private QlwApiService qlwApiService;

    /**
     * 1.获取菜单列表
     * （1）.系统管理员：显示所有菜单信息
     * （2）.当前平台管理员：显示平台所有菜单信息
     *
     * @param menu 菜单参数
     * @return 菜单列表
     */
    @Override
    public List<SysMenu> selectMenuList(SysMenu menu) {
        List<SysMenu> menuList;
        //判断是否为系统管理员或平台管理员
//        if (sysAdminService.isAdmin((Long) menu.getParams().get("userId"), (Long) menu.getParams().get("id"))) {
//            menuList = sysMenuDao.selectMenuList(menu);
//        }
//        else {
        menuList = sysMenuDao.selectMenuListByUserId(menu);
        if (!CollectionUtils.isEmpty(menuList)) {
            // 去除不是完整的链路
            Map<Integer, SysMenu> menuMap = menuList.stream().collect(Collectors.toMap(SysMenu::getId, s -> s, (key1, key2) -> key2));
            Iterator<SysMenu> iterator = menuList.iterator();
            HashSet<Integer> noParentNodeId = new HashSet<>();
            while (iterator.hasNext()) {
                SysMenu next = iterator.next();
                boolean validParentChain = hasValidParentChain(next, menuMap, noParentNodeId);
                if (!validParentChain) {
                    iterator.remove();
                }
            }
        }
//        }
        logger.info("用户：{}，查询菜单列表", menu.getParams().get("userId"));
        return menuList;
    }

    /**
     * 2.根据菜单编号获取详细信息
     */
    @Override
    public SysResult<?> selectMenuById(Integer menuId) {
        SysMenu sysMenu = sysMenuDao.selectMenuById(menuId);
        return SysResult.success(sysMenu);
    }

    /**
     * 3.通过用户及企业id：获取菜单下拉树列表
     */
    @Override
    public SysResult<?> treeSelect(SysMenu menu) {
        List<SysMenu> menuList;
        //判断是否为系统管理员或平台管理员
//        if (sysAdminService.isAdmin((Long) menu.getParams().get("userId"), menu.getPlatformId())) {
//            menuList = sysMenuDao.selectMenuListByPlatformId(menu);
//        }
//        else {
        menuList = sysMenuDao.selectMenuListAll(menu.getPlatformId());
//        }
        return SysResult.success(buildMenuTreeSelect(menuList));

    }


    /**
     * 5.新增菜单
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public SysResult<?> addMenu(Long boId, SysMenu menu) {
        //1.0 参数非空判断
        if (StringUtils.isEmpty(menu.getTitle())) {
            return SysResult.fail(
                "新增菜单'" + menu.getTitle() + "'失败，参数错误：title || enterpriseId 不能为空");
        }
        //1.1 外部链接必须以http(s)开头（按钮不校验）
        if (menu.getType() != 3 && Constants.YES_FRAME == menu.getIsLink() && !StringUtils.startsWithAny(
            menu.getPath(), HTTP, HTTPS)) {
            return SysResult.fail("新增菜单'" + menu.getTitle() + "'失败，地址必须以http(s)://开头");
        }

        //1.2 菜单不可附属其他平台菜单
//        if (!(Constants.ZERO == menu.getParentId())) {
//            SysMenu sysMenuPo = sysMenuDao.selectMenuById(menu.getParentId());
//            if (!menu.getPlatformId().equals(sysMenuPo.getPlatformId())) {
//                return SysResult.fail("新增菜单'" + menu.getTitle() + "'失败，菜单不可附属其他平台菜单");
//            }
//        }
        //1.3 非超级平台
//        if (!Constants.SUPER_PLAT.equals(id.toString())) {
//            if (menu.getPlatformId().longValue() != id.longValue()) {
//                return SysResult.fail("新增菜单'" + menu.getTitle() + "'失败，不同平台");
//            }
//        }
        //2.0 是admin用户 新增
//        if (sysAdminService.isAdmin(boId, id)) {
        menu.setCreateBy(boId.toString());
        menu.setUpdateBy(boId.toString());
        int num = sysMenuDao.insertSelective(menu);
        logger.info("用户：{}，新增菜单:{}", boId, menu.getTitle());
        return SysResult.success("新增菜单成功", num);
//        }
//        return SysResult.fail("新增菜单'" + menu.getTitle() + "'失败，超级平台不是admin");
    }

    /**
     * 6.修改菜单
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public SysResult<?> updateMenu(Long boId, SysMenu menu) {
        //1.0 参数判断
        if (ObjectUtils.isEmpty(menu.getId())) {
            return SysResult.fail("修改菜单'" + menu.getTitle() + "'失败，参数错误：id  不能为空");
        }
        if (menu.getId().equals(menu.getParentId())) {
            return SysResult.fail("修改菜单'" + menu.getTitle() + "'失败，上级菜单不能选择自己");
        }
//        SysMenu sm = sysMenuDao.selectMenuById(menu.getId());
//        menu.setPlatformId(sm.getPlatformId());

        if (Constants.YES_FRAME == menu.getIsLink() && !StringUtils.startsWithAny(menu.getPath(),
            HTTP, HTTPS)) {
            return SysResult.fail("修改菜单'" + menu.getTitle() + "'失败，地址必须以http(s)://开头");
        }
        //1.2 菜单不可附属其他平台菜单
//        if (!StringUtils.isEmpty(menu.getParentId().toString()) && !(Constants.ZERO == menu.getParentId())) {
//            SysMenu sysMenuPo = sysMenuDao.selectMenuById(menu.getParentId());
//            if (!menu.getPlatformId().equals(sysMenuPo.getPlatformId())) {
//                return SysResult.fail("修改菜单'" + menu.getTitle() + "'失败，菜单不可附属其他平台菜单");
//            }
//        }
        //1.3 非超级平台
//        if (!Constants.SUPER_PLAT.equals(id.toString())) {
//            if (menu.getPlatformId().longValue() != id.longValue()) {
//                return SysResult.fail("修改菜单'" + menu.getTitle() + "'失败，不同平台");
//            }
//        }
        //1.4 管理员
//        if (sysAdminService.isAdmin(boId, id)) {
        menu.setCreateBy(boId.toString());
        int num = sysMenuDao.updateByPrimaryKeySelective(menu);
        logger.info("用户：{}，修改菜单:{}", boId, menu.getId());
        return SysResult.success("修改菜单成功", num);
//        }
//        return SysResult.fail("修改菜单'" + menu.getTitle() + "'失败，用户不是admin");
    }

    /**
     * 7.删除菜单
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public SysResult<?> deleteMenuById(Long boId, Integer menuId) {
        if (hasChildByMenuId(menuId)) {
            return SysResult.fail("存在子菜单,不允许删除");
        }
        //1.3 非超级平台
//        if (!Constants.SUPER_PLAT.equals(id.toString())) {
//            SysMenu menu = sysMenuDao.selectMenuById(menuId);
//            if (menu.getPlatformId().longValue() != id) {
//                return SysResult.fail("删除菜单'" + menu.getTitle() + "'失败，不同平台");
//            }
//        }
//        if (sysAdminService.isAdmin(boId, id)) {
        sysMenuDao.deleteByPrimaryKey(menuId);
        logger.info("用户：{}，删除菜单:{}", boId, menuId);
        return SysResult.success("删除菜单成功");
//        }
//        return SysResult.fail("删除菜单'" + menuId + "'失败，用户不是admin");

    }

    /**
     * 8.构建前端所需要树结构
     *
     * @param menus 菜单列表
     * @return 树结构列表
     */
    @Override
    public List<SysMenu> buildMenuTree(List<SysMenu> menus) {
        List<SysMenu> returnList = new ArrayList<>();
        List<Long> tempList = new ArrayList<>();
        for (SysMenu mn : menus) {
            tempList.add(mn.getId().longValue());
        }

        for (SysMenu menu : menus) {
            // 如果是顶级节点, 遍历该父节点的所有子节点
            if (!tempList.contains(menu.getParentId().longValue())) {
                recursionFn(menus, menu);
                returnList.add(menu);
            }
        }
        if (returnList.isEmpty()) {
            returnList = menus;
        }
        return returnList;
    }

    /**
     * 9.构建前端所需要下拉树结构
     *
     * @param menus 菜单列表
     * @return 下拉树结构列表
     */
    @Override
    public List<TreeSelect> buildMenuTreeSelect(List<SysMenu> menus) {
        List<SysMenu> menuTrees = buildMenuTree(menus);
        return menuTrees.stream().map(TreeSelect::new).collect(Collectors.toList());
    }

//    /**
//     * 10.查询角色所属菜单
//     */
//    @Override
//    public List<Integer> selectMenuListByRoleId(Long roleId) {
//        return sysMenuDao.selectMenuListByRoleId(roleId);
//    }

    /**
     * 12.是否存在菜单子节点
     *
     * @param menuId 菜单ID
     * @return 结果 true 存在 false 不存在
     */
    @Override
    public boolean hasChildByMenuId(Integer menuId) {
        int result = sysMenuDao.hasChildByMenuId(menuId);
        return result > 0;
    }

    /**
     * 14.获取菜单perms
     *
     * @param user 用户
     * @return
     */
//    @Override
//    public Set<String> selectMenuPermsByUserId(SysAdmin user) {
//
//        List<String> perms = sysMenuDao.selectMenuPermsByUserId(user);
//        Set<String> permsSet = new HashSet<>();
//        for (String perm : perms) {
//            if (StringUtils.isNotEmpty(perm)) {
//                permsSet.addAll(Arrays.asList(perm.trim().split(",")));
//            }
//        }
//        return permsSet;
//    }

    /**
     * 15.通过用户获取菜单
     */
    @Override
    public SysResult<?> selectMenuTreeByUserId(String enterpriseId, String boId, Long platformId) {
        logger.info("enterpriseId: {}, boID：{}", enterpriseId, boId);
        // 获取所有本系统菜单集合
        JSONObject jsonObject = new JSONObject();
        // 获取企联网菜单集合
        List<QlwPermissionMenuListVo> qlwPermissionMenuList = qlwApiService.getQlwPermissionMenuList(
            boId, enterpriseId);
        logger.info("qlwPermissionMenuList: {}", qlwPermissionMenuList);
        if (CollectionUtils.isEmpty(qlwPermissionMenuList)) {
            jsonObject.put("menus", Lists.newArrayListWithExpectedSize(1));
            jsonObject.put("permissions", Lists.newArrayListWithExpectedSize(1));
            // 如果企联网返回空列表，证明没有可用菜单。
            return SysResult.success(jsonObject);
        }
        List<SysMenu> menus = getSysMenuList(platformId);
        List<RouterVo> refactorMenus = Lists.newArrayList();
        Set<String> permissions = Sets.newHashSet();
        Map<String, SysMenu> menuMap = menus.stream().filter(m -> StringUtils.isNotEmpty(m.getQlwMenuId()))
            .collect(Collectors.toMap(SysMenu::getQlwMenuId, Function.identity(), (k1, k2) -> k1));
        // Map<父节点ID，按钮>
        Map<Integer, List<SysMenu>> menusGroups = menus.stream()
            .filter(m -> m.getType().equals(3) && m.getParentId() != 0)
            .collect(Collectors.groupingBy(SysMenu::getParentId));
        qlwPermissionMenuList.forEach(q -> {
            if (!menuMap.containsKey(q.getNumericalOrder())) {
                return;
            }
            RouterVo routerVoOne = new RouterVo();
            refactorMenus.add(routerVoOne);
            routerVoOne.setComponent(LAYOUT);
            buildMenuName(routerVoOne, q, menuMap, permissions, menusGroups);
            if (CollectionUtils.isEmpty(q.getChildren())) {
                return;
            }
            routerVoOne.setAlwaysShow(Boolean.TRUE);
            List<RouterVo> routerVoTwo = Lists.newArrayList();
            routerVoOne.setChildren(routerVoTwo);
            q.getChildren().forEach(qTow -> {
                RouterVo routerVoTw = new RouterVo();
                routerVoTwo.add(routerVoTw);
                buildMenuName(routerVoTw, qTow, menuMap, permissions, menusGroups);
                if (CollectionUtils.isEmpty(qTow.getChildren())) {
                    return;
                }
                routerVoTw.setAlwaysShow(Boolean.TRUE);
                List<RouterVo> routerVoThree = Lists.newArrayList();
                routerVoTw.setChildren(routerVoThree);
                qTow.getChildren().forEach(qTh -> {
                    RouterVo routerVoTh = new RouterVo();
                    routerVoThree.add(routerVoTh);
                    buildMenuName(routerVoTh, qTh, menuMap, permissions, menusGroups);
                });
            });
        });
        jsonObject.put("menus", refactorMenus);
        jsonObject.put("permissions", permissions);
        return SysResult.success(jsonObject);
    }

    /**
     * 15.通过用户获取菜单
     */
    @Override
    public SysResult<?> selectMenuTreeByUserId(String boId, Long platformId, String enterpriseId) {
        logger.info("boID：{}, platformId:【{}】", boId, platformId);
        // 获取所有本系统菜单集合
        JSONObject jsonObject = new JSONObject();
        // 获取所有有效的菜单集合
        Map<Long, SysMenu> sysMenuMap = sysMenuDao.selectEffectiveAllMenuList(platformId);
        if (org.springframework.util.CollectionUtils.isEmpty(sysMenuMap)){
            logger.warn("没有有效的菜单，boId:【{}】", boId);
            return SysResult.fail(403, "没有生效的菜单的!");
        }
        List<String> collect = sysMenuMap.values().stream().map(SysMenu::getQlwMenuId).filter(org.apache.commons.lang3.StringUtils::isNotBlank).toList();
        if (CollectionUtils.isEmpty(collect)){
            logger.warn("和企联网绑定的有效菜单个数为空， boId:【{}】",boId);
            return SysResult.fail(403, "和企联网绑定的有效菜单个数为空!");
        }
        String menuIds = String.join(",", collect);
        // 获取企联网菜单权限集合
        if (StringUtils.isBlank(enterpriseId)){
            enterpriseId = QlwConstants.PERMISSION_DEFAULT_ENTERPRISE_ID;
        }
        Map<String, QlwPermissionCheckResultVo> qlwPermissionMap = qlwApiService.checkQlwPermissionList(
                boId, enterpriseId, menuIds);
        logger.info("checkQlwPermissionList: {}", qlwPermissionMap);
        if (org.springframework.util.CollectionUtils.isEmpty(qlwPermissionMap)) {
            jsonObject.put("menus", Lists.newArrayListWithExpectedSize(1));
            jsonObject.put("permissions", Lists.newArrayListWithExpectedSize(1));
            // 如果企联网返回空列表，证明没有可用菜单。
            return SysResult.success(jsonObject);
        }
        List<SysMenu> menus = getSysMenuList(platformId);
        // 菜单集合
        List<RouterVo> routerVos = buildPermissionTree(menus, qlwPermissionMap);
       logger.info("获取的结果是：【{}】", routerVos);
        if (CollectionUtils.isEmpty(routerVos)){
            logger.warn("没有任务有权限的目录，boId:【{}】", boId);
            return SysResult.fail(403, "没有权限!");
        }
        HashSet<String> permissions = packagePermissionList(qlwPermissionMap, menus);
        jsonObject.put("menus", routerVos);
        jsonObject.put("permissions", permissions);
        return SysResult.success(jsonObject);
    }

    /**
     * 获取权限集合
     * @param qlwPermissionMap 企联网权限集合
     * @param menus 菜单集合
     * @return 权限集合
     */
    private HashSet<String> packagePermissionList(Map<String, QlwPermissionCheckResultVo> qlwPermissionMap, List<SysMenu> menus) {
        HashSet<String> permissions = new HashSet<>();
        for (SysMenu menu : menus) {
            Integer type = menu.getType();
            if (type == 1){
//                logger.info("type == 1");
            }else if (type == 2 ){
                String permission = menu.getPermission();
                if (StringUtils.isBlank(permission)){
//                    logger.warn("菜单：【{}】的permission为空！", menu.getId());
                    continue;
                }
                String qlwMenuId = menu.getQlwMenuId();
                QlwPermissionCheckResultVo item = qlwPermissionMap.get(qlwMenuId);
                if (item!=null){
                    permissions.add(permission);
                }
            }else if (type == 3){
                String permission = menu.getPermission();
                if (StringUtils.isBlank(permission)){
                    logger.warn("Exception 菜单：【{}】的permission为空！", menu.getId());
                    continue;
                }
                String pcCode = menu.getPcCode();
                if (StringUtils.isBlank(pcCode)){
                    logger.warn("Exception 菜单：【{}】的pcCode为空！", menu.getId());
                    continue;
                }
                String qleMenuId = pcCode.split(SPLIT_TAG)[0];
                QlwPermissionCheckResultVo item = qlwPermissionMap.get(qleMenuId);
                if (item!=null){
                    boolean has = (Integer.parseInt(item.getCDictCode()) & Integer.parseInt(pcCode.split(SPLIT_TAG)[1])) > 0;
                    if (has){
                        permissions.add(menu.getPermission());
                    }
                }
            }else {
                logger.error("类型：【{}】异常", type);
                throw new RuntimeException("类型异常");
            }
        }
        return  permissions;
    }


    private List<SysMenu> getSysMenuList(Long platformId) {
//        Object o = redisService.get(SYS_MENU_KEY);
//        if (!Objects.isNull(o)) {
//            return JSON.parseArray(o.toString(), SysMenu.class);
//        }
        List<SysMenu> menus = sysMenuDao.selectMenuListAll(platformId);
        if (CollectionUtils.isEmpty(menus)) {
            return Collections.emptyList();
        }
        return menus;
    }

    private void buildMenuName(RouterVo routerVo, QlwPermissionMenuListVo q,
        Map<String, SysMenu> menuMap, Set<String> permissions,
        Map<Integer, List<SysMenu>> menusGroups) {

        if (menuMap.containsKey(q.getNumericalOrder())) {
            SysMenu sysMenu = menuMap.get(q.getNumericalOrder());
            routerVo.setName(StringUtils.capitalize(sysMenu.getPath()));
            routerVo.setPath(CollectionUtils.isNotEmpty(q.getChildren()) ? "/" + sysMenu.getPath() : sysMenu.getPath());
            // 地址
            if (StringUtils.isNotEmpty(sysMenu.getComponent())) {
                routerVo.setComponent(sysMenu.getComponent());
            }
            if (StringUtils.isNotEmpty(sysMenu.getPermission())) {
                permissions.add(sysMenu.getPermission());
            }
            if (menusGroups.containsKey(sysMenu.getId())) {
                // 组合权限   code 取余
                // 2302271352540000150:1
                permissions.addAll(menusGroups.get(sysMenu.getId()).stream().filter(
                        l -> (q.getCode() & Integer.parseInt(l.getPcCode().split(SPLIT_TAG)[1])) > 0)
                    .map(SysMenu::getPermission).toList());
            }
            routerVo.setMeta(new MetaVo().setTitle(q.getName()).setIcon(sysMenu.getIcon()));
            if (StringUtils.isEmpty(routerVo.getComponent()) && CollectionUtils.isNotEmpty(
                q.getChildren())) {
                routerVo.setComponent(PARENT_VIEW);
            }
            return;
        }

        MetaVo metaVo = new MetaVo().setTitle(q.getName()).setIcon("chart");
        routerVo.setMeta(metaVo);
        routerVo.setName(q.getHref());
        routerVo.setPath(innerLinkReplaceEach(q.getHref()));
        // 地址
        if (ZERO_STR.equals(q.getPid())) {
            return;
        }
        if (CollectionUtils.isNotEmpty(q.getChildren())) {
            routerVo.setComponent(PARENT_VIEW);
            return;
        }
        metaVo.setLink(q.getHref());
        routerVo.setComponent(INNER_LINK);
    }

    /**
     * 16.构建前端路由所需要的菜单
     *
     * @param menus 菜单列表
     * @return 路由列表
     */
    @Override
    public List<RouterVo> buildRouterMenus(List<SysMenu> menus) {
        List<RouterVo> routers = new LinkedList<>();
        for (SysMenu menu : menus) {   //1.过滤前台菜单和按钮
            if (menu.getForward() == 0 || menu.getType() == 3) {
                continue;
            }
            //2.组合路由
            RouterVo router = new RouterVo();
            router.setHidden(menu.getHidden());
            router.setName(getRouteName(menu));
            router.setPath(getRouterPath(menu));
            router.setComponent(getComponent(menu));
            if (StringUtils.isNotEmpty(menu.getQuery())) {
                router.setQuery(menu.getQuery());
            }
            router.setMeta(new MetaVo().setTitle(menu.getTitle()).setIcon(menu.getIcon()).setNoCache(menu.getNoCache()));
            List<SysMenu> cMenus = menu.getChildren();
            //3.如果是目录，且有Children
            if (!cMenus.isEmpty() && Constants.TYPE_DIR == menu.getType()) {
                router.setAlwaysShow(true);
                router.setRedirect("noRedirect");
                router.setChildren(buildRouterMenus(cMenus));
            }
            else if (isMenuFrame(menu)) {
                //4.如果是菜单 增加一个子菜单
                List<RouterVo> childrenList = new ArrayList<>();
                RouterVo children = new RouterVo();
                children.setPath(menu.getPath());
                children.setComponent(menu.getComponent());
                children.setName(StringUtils.capitalize(menu.getPath()));
                children.setMeta(new MetaVo().setTitle(menu.getTitle()).setIcon(menu.getIcon()) .setNoCache(menu.getNoCache()));
                childrenList.add(children);
                router.setChildren(childrenList);
            }
            routers.add(router);
        }
        return routers;
    }

    /**
     * ##1.递归列表
     *
     * @param list 菜单集合
     * @param t    当前菜单
     */
    private void recursionFn(List<SysMenu> list, SysMenu t) {
        // 得到子节点列表
        List<SysMenu> childList = getChildList(list, t);
        t.setChildren(childList);
        for (SysMenu tChild : childList) {
            if (hasChild(list, tChild)) {
                recursionFn(list, tChild);
            }
        }
    }

    /**
     * ##2.得到子节点列表
     */
    private List<SysMenu> getChildList(List<SysMenu> list, SysMenu t) {
        List<SysMenu> tlist = new ArrayList<>();
        for (SysMenu n : list) {
            if (n.getParentId().longValue() == t.getId().longValue()) {
                tlist.add(n);
            }
        }
        return tlist;
    }

    /**
     * ##3.判断是否有子节点
     */
    private boolean hasChild(List<SysMenu> list, SysMenu t) {
        return !getChildList(list, t).isEmpty();
    }

    /**
     * ##4.根据父节点的ID获取所有子节点
     *
     * @param list     分类表
     * @param parentId 传入的父节点ID
     * @return String
     */
    public List<SysMenu> getChildPerms(List<SysMenu> list, int parentId) {
        List<SysMenu> returnList = new ArrayList<>();
        for (SysMenu t : list) {
            // 一、根据传入的某个父节点ID,遍历该父节点的所有子节点
            if (t.getParentId() == parentId) {
                recursionFn(list, t);
                returnList.add(t);
            }
        }
        return returnList;
    }

    /**
     * ##5.获取路由名称
     *
     * @param menu 菜单信息
     * @return 路由名称
     */
    public String getRouteName(SysMenu menu) {
        return StringUtils.capitalize(menu.getPath());
    }

    /**
     * ##6.获取路由地址
     *
     * @param menu 菜单信息
     * @return 路由地址
     */
    public String getRouterPath(SysMenu menu) {
        String routerPath = menu.getPath();
        // 非外链并且是一级目录（类型为目录）
        if (isDirFrame(menu)) {
            routerPath = "/" + menu.getPath();
        }
        //非外链且一级菜单
        if (isMenuFrame(menu)) {
            routerPath = "/";
        }
        return routerPath;
    }

    /**
     * ##7.获取组件信息
     *
     * @param menu 菜单信息
     * @return 组件信息
     */
    public String getComponent(SysMenu menu) {
        //1.默认目录
        String component = LAYOUT;
        //2.组件不为空并且是菜单
        if (!StringUtils.isEmpty(menu.getComponent()) && !isMenuFrame(menu) && isMeunType(menu)) {
            component = menu.getComponent();
        }
        return component;
    }

    /**
     * ##8.一级菜单非外链
     *
     * @param menu 菜单信息
     * @return 结果
     */
    public boolean isMenuFrame(SysMenu menu) {
        return (0 == menu.getParentId()) && (Constants.TYPE_MENU == menu.getType()) && menu.getIsLink() == Constants.NO_FRAME;
    }

    /**
     * ##9.一级目录非外链
     *
     * @param menu 菜单信息
     * @return 结果
     */
    public boolean isDirFrame(SysMenu menu) {
        return (0 == menu.getParentId()) && (Constants.TYPE_DIR == menu.getType()) && menu.getIsLink() == Constants.NO_FRAME;
    }

    /**
     * ##9.是否为菜单内部跳转
     *
     * @param menu 菜单信息
     * @return 结果
     */
    public boolean isMeunType(SysMenu menu) {
        return (Constants.TYPE_MENU == menu.getType()) && menu.getIsLink() == Constants.NO_FRAME;
    }


    /**
     * ##10.内链域名特殊字符替换
     *
     * @return 替换后的内链域名
     */
    public String innerLinkReplaceEach(String path) {
        return StringUtils.replaceEach(path,
            new String[]{HTTPS, HTTP, WWW, SEPARATOR_QUESTION, SEPARATOR_EQUAL, SEPARATOR_AND,
                SEPARATOR_FULL_STOP},
            new String[]{"", "", "", "/", "/", "/", "/"});
    }

    /**
     * 组装router
     * @param sysMenuList 菜单列表
     * @return routerVos
     */
    public List<RouterVo> buildPermissionTree(List<SysMenu> sysMenuList, Map<String, QlwPermissionCheckResultVo> qlwPermissionMap) {
        List<RouterVo> routerVos = buildParent(sysMenuList, qlwPermissionMap);
        if (org.springframework.util.CollectionUtils.isEmpty(routerVos)){
            return routerVos;
        }
        routerVos.removeIf(next -> CollectionUtils.isEmpty(next.getChildren()));
        return routerVos;
    }

    /**
     * 组装parent
     * @param sysMenuList       菜单列表
     * @param qlwPermissionMap  权限map
     * @return routerVos
     */
    public List<RouterVo> buildParent(List<SysMenu> sysMenuList, Map<String, QlwPermissionCheckResultVo> qlwPermissionMap) {
        // parentId等于0 等价于企联网菜单分类 不用考虑权限 只需要考虑有没有子类
        List<SysMenu> sysMenus = sysMenuList.stream().filter(item -> item.getParentId() == 0).toList();
        if (CollectionUtils.isEmpty(sysMenus)){
            return Collections.emptyList();
        }
        ArrayList<RouterVo> resultList = new ArrayList<>();
        // parentId等于0的菜单
        for (SysMenu item : sysMenus) {
            RouterVo routerVo = new RouterVo();
            routerVo.setComponent(LAYOUT);
            routerVo.setPath("/" + item.getPath());
            ArrayList<String> per = new ArrayList<>();
            if (org.apache.commons.lang3.StringUtils.isNotBlank(item.getPermission())) {
                per.add(item.getPermission());
            }
            routerVo.setPermissions(per);
            MetaVo metaVo = new MetaVo();
            metaVo.setIcon(item.getIcon());
            metaVo.setTitle(item.getTitle());
            metaVo.setNoCache(item.getNoCache());
            metaVo.setLink(item.getLinkUrl());
            routerVo.setMeta(metaVo);
            routerVo.setAlwaysShow(true);
            routerVo.setType(item.getType());
            routerVo.setChildren(getPermissionsChildrenList(item.getId(), qlwPermissionMap, sysMenuList));
            resultList.add(routerVo);
        }
        return resultList;
    }

    /**
     * 组装children
     * @param parentId 父级id
     * @param qlwPermissionMap 权限map
     * @param sysMenuList 菜单集合
     * @return children集合
     */
    private List<RouterVo> getPermissionsChildrenList(Integer parentId, Map<String, QlwPermissionCheckResultVo> qlwPermissionMap, List<SysMenu> sysMenuList) {
        List<SysMenu> collect = sysMenuList.stream().filter(item -> item.getParentId().equals(parentId)).toList();
        if (org.springframework.util.CollectionUtils.isEmpty(collect)){
            return Collections.emptyList();
        }
        ArrayList<RouterVo> resultList = new ArrayList<>();
        for (SysMenu item : collect) {
            if (item.getType() == 2){
                QlwPermissionCheckResultVo permission = qlwPermissionMap.get(item.getQlwMenuId());
                if (permission != null && Integer.parseInt(permission.getCDictCode()) > 0) {
                    RouterVo routerVo = new RouterVo();
                    routerVo.setComponent(item.getComponent());
                    routerVo.setPath(item.getPath());
                    routerVo.setName(item.getTitle());
                    ArrayList<String> per = new ArrayList<>();
                    if (org.apache.commons.lang3.StringUtils.isNotBlank(item.getPermission())){
                        per.add(item.getPermission());
                    }
                    routerVo.setPermissions(per);
                    MetaVo metaVo = new MetaVo();
                    metaVo.setIcon(item.getIcon());
                    metaVo.setTitle(item.getTitle());
                    metaVo.setNoCache(item.getNoCache());
                    metaVo.setLink(item.getLinkUrl());
                    routerVo.setMeta(metaVo);
                    routerVo.setHidden(item.getHidden());
                    routerVo.setChildren(getPermissionsChildrenList(item.getId(), qlwPermissionMap, sysMenuList));
                    routerVo.setType(item.getType());
                    resultList.add(routerVo);
                }
            } else if (item.getType()  == 1){
                RouterVo routerVo = new RouterVo();
                routerVo.setComponent("ParentView");
                String parentMenuPath = getParentMenuPath(sysMenuList, item.getParentId());
                if (StringUtils.isNotBlank(parentMenuPath)){
                    routerVo.setPath("/"+parentMenuPath+"/"+ item.getPath());
                } else {
                    routerVo.setPath("/"+ item.getPath());
                }
                ArrayList<String> per = new ArrayList<>();
                if (org.apache.commons.lang3.StringUtils.isNotBlank(item.getPermission())) {
                    per.add(item.getPermission());
                }
                routerVo.setPermissions(per);
                MetaVo metaVo = new MetaVo();
                metaVo.setIcon(item.getIcon());
                metaVo.setTitle(item.getTitle());
                metaVo.setNoCache(item.getNoCache());
                metaVo.setLink(item.getLinkUrl());
                routerVo.setMeta(metaVo);
                routerVo.setAlwaysShow(true);
                routerVo.setChildren(getPermissionsChildrenList(item.getId(), qlwPermissionMap, sysMenuList));
                routerVo.setType(item.getType());
                resultList.add(routerVo);
            }
        }
        return  resultList;
    }

    /**
     * 获取parent path
     * @param sysMenuList 菜单集合
     * @param parentId 父级id
     * @return parent path
     */
    private String getParentMenuPath(List<SysMenu> sysMenuList, Integer parentId){
        if (CollectionUtils.isEmpty(sysMenuList) || null == parentId){
            return "";
        }
        for (SysMenu sysMenu : sysMenuList) {
            if (parentId.equals(sysMenu.getId())){
                return sysMenu.getPath();
            }
        }
        return "";
    }


    /**
     * 是否是完整的链路
     * @param sysMenu 菜单
     * @param menuMap 菜单map
     * @param noParentNodeId 无父节点id
     * @return 是否是完整的链路
     */
    private boolean hasValidParentChain(SysMenu sysMenu, Map<Integer, SysMenu> menuMap, Set<Integer> noParentNodeId) {
        if (menuMap.isEmpty()) {
            return false;
        }
        Integer parentId = sysMenu.getParentId();
        if (parentId == 0) {
            return true;
        }
        SysMenu parentMenu = menuMap.get(parentId);
        if (null == parentMenu) {
            noParentNodeId.add(sysMenu.getId());
            return false;
        }
        if (!CollectionUtils.isEmpty(noParentNodeId) && noParentNodeId.contains(parentId)) {
            noParentNodeId.add(sysMenu.getId());
            return false;
        }
        return hasValidParentChain(parentMenu, menuMap, noParentNodeId);

    }

}
