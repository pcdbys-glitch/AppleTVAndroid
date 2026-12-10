<?php
namespace addons\apptvhome\controller;

use think\addons\Controller;
use think\Db;
use think\Cache;

require_once __DIR__ . '/Schema.php';

class Api extends Controller
{
    public function index()
    {
        $cfg = get_addon_config('apptvhome');
        if (!is_array($cfg)) $cfg = array();
        $level = isset($cfg['recommend_level']) ? max(0, min(99, intval($cfg['recommend_level']))) : 9;
        $slideLimit = isset($cfg['slide_limit']) ? max(1, min(30, intval($cfg['slide_limit']))) : 8;
        $categoryLimit = isset($cfg['category_limit']) ? max(1, min(50, intval($cfg['category_limit']))) : 12;
        $cacheSeconds = isset($cfg['cache_seconds']) ? max(0, min(86400, intval($cfg['cache_seconds']))) : 600;
        // Automatically collect player identifiers from enabled video records.
        $playerRemarks = array();
        try {
            $sourceRows = Db::name('vod')->where('vod_status', 1)->where('vod_play_from', '<>', '')->field('vod_play_from')->group('vod_play_from')->limit(500)->select();
            foreach ($sourceRows ?: array() as $sourceRow) {
                foreach (explode('$$$', (string)$sourceRow['vod_play_from']) as $source) {
                    $source = trim($source);
                    if ($source !== '' && !isset($playerRemarks[$source])) $playerRemarks[$source] = $source;
                }
            }
            ksort($playerRemarks);
        } catch (\Exception $e) {
            \think\Log::record('apptvhome api player scan: '.$e->getMessage(), 'error');
        }
        $cacheKey = 'apptvhome_v2_' . md5(json_encode(array($level, $slideLimit, $categoryLimit, isset($cfg['category_ids']) ? $cfg['category_ids'] : '', $playerRemarks)));

        if ($cacheSeconds > 0) {
            $cached = Cache::get($cacheKey);
            if (is_array($cached)) return json($cached);
        }

        try {
            $categoryQuery = Db::name('type')->where('type_status', 1)->order('type_sort asc,type_id asc');
            $allCategories = $categoryQuery->field('type_id,type_pid,type_name')->select();
            $allCategories = is_array($allCategories) ? $allCategories : array();

            $allowedIds = array();
            $rawIds = isset($cfg['category_ids']) ? trim((string)$cfg['category_ids']) : '';
            if ($rawIds !== '') {
                foreach (preg_split('/[^0-9]+/', $rawIds) as $id) {
                    $id = intval($id);
                    if ($id > 0) $allowedIds[] = $id;
                }
                $allowedIds = array_unique($allowedIds);
            }

            $roots = array();
            $visibleIds = array();
            foreach ($allCategories as $cat) {
                if (intval($cat['type_pid']) === 0 && (empty($allowedIds) || in_array(intval($cat['type_id']), $allowedIds, true))) {
                    $roots[] = $cat;
                    $visibleIds[intval($cat['type_id'])] = true;
                }
            }
            // Keep descendants of the selected root categories so APP category pages
            // can still discover their complete subcategory tree.
            $changed = true;
            while ($changed) {
                $changed = false;
                foreach ($allCategories as $cat) {
                    $parentId = intval($cat['type_pid']);
                    $id = intval($cat['type_id']);
                    if ($parentId > 0 && isset($visibleIds[$parentId]) && !isset($visibleIds[$id])) {
                        $visibleIds[$id] = true;
                        $changed = true;
                    }
                }
            }
            $visibleCategories = array();
            foreach ($allCategories as $cat) {
                if (isset($visibleIds[intval($cat['type_id'])])) $visibleCategories[] = $cat;
            }

            $featuredRows = Db::name('vod')
                ->where('vod_status', 1)
                ->where('vod_level', $level)
                ->order('vod_time desc,vod_id desc')
                ->limit($slideLimit)
                ->field('vod_id,type_id,vod_name,vod_pic,vod_pic_slide,vod_remarks,vod_blurb,vod_content,vod_year,vod_area,vod_score')
                ->select();
            $featured = array();
            foreach ($featuredRows ?: array() as $row) {
                if (empty($row['vod_pic_slide'])) $row['vod_pic_slide'] = isset($row['vod_pic']) ? $row['vod_pic'] : '';
                $featured[] = $row;
            }

            $payload = array(
                'code' => 1,
                'msg' => 'ok',
                'generated_at' => time(),
                'config' => array(
                    'recommend_level' => $level,
                    'slide_limit' => $slideLimit,
                    'category_limit' => $categoryLimit,
                    'cache_seconds' => $cacheSeconds,
                    'splash_image' => isset($cfg['splash_image']) ? (string)$cfg['splash_image'] : '',
                    'splash_duration' => isset($cfg['splash_duration']) ? max(1000, min(10000, intval($cfg['splash_duration']))) : 2200,
                ),
                'categories' => array_values($roots),
                'all_categories' => array_values($visibleCategories),
                'featured' => $featured,
                'player_remarks' => $playerRemarks,
                'player_sources' => array_keys($playerRemarks),
                'player_sources' => array_keys($playerRemarks),
            );
            if ($cacheSeconds > 0) Cache::set($cacheKey, $payload, $cacheSeconds);
            return json($payload);
        } catch (\Exception $e) {
            \think\Log::record('apptvhome api: ' . $e->getMessage(), 'error');
            return json(array('code' => 0, 'msg' => '首页数据暂时不可用'));
        }
    }
    public function member()
    {
        Schema::ensure();
        $check = model('User')->checkLogin();
        if (!is_array($check) || intval($check['code']) !== 1) {
            return json(array('code' => 1401, 'msg' => '请先登录网站会员账号。'));
        }
        $info = $check['info'];
        $groupIds = array_map('intval', explode(',', (string)(isset($info['group_id']) ? $info['group_id'] : '1')));
        $groupId = empty($groupIds) ? 1 : max($groupIds);
        $endTime = isset($info['user_end_time']) ? intval($info['user_end_time']) : 0;
        $groupName = isset($info['group']['group_name']) ? $info['group']['group_name'] : '普通用户';
        $meta = Db::name('apptvhome_member')->where('user_id', intval($info['user_id']))->find();
        $memberType = $meta && isset($meta['member_type']) ? $meta['member_type'] : 'vip';
        $isVip = $groupId > 2 && $endTime > time();
        return json(array(
            'code' => 1,
            'msg' => 'ok',
            'data' => array(
                'is_login' => true,
                'is_vip' => $isVip,
                'user_id' => intval($info['user_id']),
                'user_name' => (string)$info['user_name'],
                'group_id' => $groupId,
                'group_name' => (string)$groupName,
                'member_type' => (string)$memberType,
                'expires_at' => $endTime,
            ),
        ));
    }

    public function redeem()
    {
        Schema::ensure();
        $check = model('User')->checkLogin();
        if (!is_array($check) || intval($check['code']) !== 1) return json(array('code'=>1401,'msg'=>'请先登录。'));
        $info = $check['info'];
        $userId = intval($info['user_id']);
        $code = strtoupper(trim((string)$this->request->post('card_code', '')));
        if ($code === '') return json(array('code'=>0,'msg'=>'请输入卡密。'));

        Db::startTrans();
        try {
            $card = Db::name('apptvhome_card')->where('code',$code)->lock(true)->find();
            if (!$card || intval($card['status']) !== 1) { Db::rollback(); return json(array('code'=>0,'msg'=>'卡密不存在或已禁用。')); }
            $now = time();
            if (intval($card['valid_from']) > $now || (intval($card['valid_until']) > 0 && intval($card['valid_until']) < $now)) {
                Db::rollback(); return json(array('code'=>0,'msg'=>'卡密尚未生效或已过期。'));
            }
            if (intval($card['used_count']) >= intval($card['max_uses'])) {
                Db::rollback(); return json(array('code'=>0,'msg'=>'卡密兑换次数已用完。'));
            }
            $usedByUser = Db::name('apptvhome_redeem')->where('card_id',intval($card['id']))->where('user_id',$userId)->count();
            if (intval($usedByUser) >= intval($card['per_user_limit'])) {
                Db::rollback(); return json(array('code'=>0,'msg'=>'当前账号已达到此卡密的使用次数限制。'));
            }
            $user = Db::name('user')->where('user_id',$userId)->lock(true)->find();
            if (!$user) { Db::rollback(); return json(array('code'=>0,'msg'=>'账号不存在。')); }
            $groups = Db::name('group')->where('group_status',1)->where('group_id','>',2)->order('group_id asc')->select();
            if (!$groups) { Db::rollback(); return json(array('code'=>0,'msg'=>'网站尚未配置可用的 VIP 会员组。')); }
            $oldEnd = intval($user['user_end_time']);
            $base = $oldEnd > $now ? $oldEnd : $now;
            $newEnd = $base + max(1,intval($card['days'])) * 86400;
            $groupIds = array_map('intval',explode(',',(string)$user['group_id']));
            $currentGroup = empty($groupIds) ? 1 : max($groupIds);
            $vipGroupId = $currentGroup > 2 ? $currentGroup : intval($groups[0]['group_id']);
            $meta = Db::name('apptvhome_member')->where('user_id',$userId)->find();
            $oldType = $meta && isset($meta['member_type']) ? $meta['member_type'] : '';
            $memberType = ($card['card_type'] === 'experience' && $oldType !== 'vip') ? 'experience' : 'vip';
            Db::name('user')->where('user_id',$userId)->update(array('group_id'=>(string)$vipGroupId,'user_end_time'=>$newEnd));
            if ($meta) Db::name('apptvhome_member')->where('user_id',$userId)->update(array('member_type'=>$memberType,'updated_at'=>$now));
            else Db::name('apptvhome_member')->insert(array('user_id'=>$userId,'member_type'=>$memberType,'updated_at'=>$now));
            Db::name('apptvhome_card')->where('id',intval($card['id']))->setInc('used_count',1);
            Db::name('apptvhome_redeem')->insert(array(
                'card_id'=>intval($card['id']),'user_id'=>$userId,'card_code'=>$code,
                'card_type'=>$card['card_type'],'days'=>intval($card['days']),'expires_at'=>$newEnd,'created_at'=>$now
            ));
            Db::commit();
            return json(array('code'=>1,'msg'=>'兑换成功，会员期限已叠加。','data'=>array(
                'member_type'=>$memberType,'expires_at'=>$newEnd,'days'=>intval($card['days'])
            )));
        } catch (\Exception $e) {
            Db::rollback();
            \think\Log::record('apptvhome redeem: '.$e->getMessage(),'error');
            return json(array('code'=>0,'msg'=>'兑换失败，请稍后重试。'));
        }
    }

    public function redeemHistory()
    {
        Schema::ensure();
        $check = model('User')->checkLogin();
        if (!is_array($check) || intval($check['code']) !== 1) return json(array('code'=>1401,'msg'=>'请先登录。'));
        $userId = intval($check['info']['user_id']);
        $rows = Db::name('apptvhome_redeem')->where('user_id',$userId)->order('id desc')->limit(100)->select();
        return json(array('code'=>1,'msg'=>'ok','data'=>$rows ?: array()));
    }


    public function announcements()
    {
        Schema::ensure();
        $audience = 'nonmember';
        $check = model('User')->checkLogin();
        if (is_array($check) && intval($check['code']) === 1) {
            $info = $check['info'];
            $meta = Db::name('apptvhome_member')->where('user_id',intval($info['user_id']))->find();
            $end = isset($info['user_end_time']) ? intval($info['user_end_time']) : 0;
            $groups = array_map('intval',explode(',',(string)(isset($info['group_id']) ? $info['group_id'] : '1')));
            $groupId = empty($groups) ? 1 : max($groups);
            if ($end > time() && $groupId > 2) {
                $audience = ($meta && $meta['member_type'] === 'experience') ? 'experience' : 'vip';
            }
        }
        $now = time();
        $rows = Db::name('apptvhome_notice')->where('status',1)->order('is_top desc,id desc')->limit(100)->select();
        $items = array();
        foreach ($rows ?: array() as $row) {
            if (intval($row['start_at']) > 0 && intval($row['start_at']) > $now) continue;
            if (intval($row['end_at']) > 0 && intval($row['end_at']) < $now) continue;
            $target = isset($row['audience']) ? $row['audience'] : 'all';
            if ($target !== 'all' && $target !== $audience) continue;
            $items[] = array(
                'id'=>intval($row['id']),'title'=>(string)$row['title'],'content'=>(string)$row['content'],
                'type'=>(string)$row['notice_type'],'is_top'=>intval($row['is_top']),
                'created_at'=>intval($row['created_at'])
            );
        }
        return json(array('code'=>1,'msg'=>'ok','data'=>$items));
    }


    public function appConfig()
    {
        $cfg = get_addon_config('apptvhome');
        if (!is_array($cfg)) $cfg = array();
        $userCfg = isset($GLOBALS['config']['user']) && is_array($GLOBALS['config']['user']) ? $GLOBALS['config']['user'] : array();
        return json(array('code'=>1,'msg'=>'ok','data'=>array(
            'registration_enabled'=>isset($cfg['app_registration_enabled']) ? intval($cfg['app_registration_enabled']) : 1,
            'registration_gift_enabled'=>isset($cfg['registration_gift_enabled']) ? intval($cfg['registration_gift_enabled']) : 0,
            'registration_gift_days'=>isset($cfg['registration_gift_days']) ? intval($cfg['registration_gift_days']) : 3,
            'registration_gift_type'=>isset($cfg['registration_gift_type']) ? (string)$cfg['registration_gift_type'] : 'experience',
            'max_accounts_per_device'=>isset($cfg['max_accounts_per_device']) ? intval($cfg['max_accounts_per_device']) : 1,
            'allow_nonmember_play'=>isset($cfg['allow_nonmember_play']) ? intval($cfg['allow_nonmember_play']) : 1,
            'allow_nonmember_download'=>isset($cfg['allow_nonmember_download']) ? intval($cfg['allow_nonmember_download']) : 0,
            'allow_nonmember_cast'=>isset($cfg['allow_nonmember_cast']) ? intval($cfg['allow_nonmember_cast']) : 1,
            'allow_experience_play'=>isset($cfg['allow_experience_play']) ? intval($cfg['allow_experience_play']) : 1,
            'allow_experience_download'=>isset($cfg['allow_experience_download']) ? intval($cfg['allow_experience_download']) : 0,
            'cms_email_registration'=>isset($userCfg['reg_email_sms']) ? intval($userCfg['reg_email_sms']) : 0,
            'cms_phone_registration'=>isset($userCfg['reg_phone_sms']) ? intval($userCfg['reg_phone_sms']) : 0,
            'cms_registration_open'=>isset($userCfg['reg_open']) ? intval($userCfg['reg_open']) : 1
        )));
    }

}
