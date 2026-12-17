<?php
namespace addons\apptvhome;

use think\Addons;
use think\Db;
use Exception;
use think\Log;

class Apptvhome extends Addons
{
    public function install()
    {
        return true;
    }

    public function uninstall()
    {
        return true;
    }


    /**
     * Enforce a true minimum interval between APP keyword searches.
     * The UPDATE is atomic, so parallel requests cannot both pass.
     */
    private function consumeSearchCooldown($key, $interval)
    {
        $interval = max(1, intval($interval));
        require_once __DIR__ . '/controller/Schema.php';
        \addons\apptvhome\controller\Schema::ensure();
        $prefix = config('database.prefix');
        if (!is_string($prefix)) $prefix = 'mac_';
        $prefix = preg_replace('/[^a-zA-Z0-9_]/', '', $prefix);
        $table = chr(96).$prefix.'apptvhome_rate_limit'.chr(96);
        $bucket = hash('sha256', 'search-cooldown|'.(string)$key);
        $now = time();
        Db::execute(
            "INSERT IGNORE INTO ".$table." (bucket_key,window_start,hits,updated_at) VALUES (?,0,0,0)",
            array($bucket)
        );
        $affected = Db::execute(
            "UPDATE ".$table." SET updated_at=?, hits=hits+1 WHERE bucket_key=? AND (updated_at=0 OR updated_at<=?)",
            array($now, $bucket, $now-$interval)
        );
        if (intval($affected) > 0) return array(true, 0);
        $row = Db::name('apptvhome_rate_limit')->where('bucket_key',$bucket)->find();
        if (is_object($row) && method_exists($row, 'toArray')) $row = $row->toArray();
        $last = is_array($row) && isset($row['updated_at']) ? intval($row['updated_at']) : $now;
        return array(false, max(1, $last+$interval-$now));
    }

    private function enforceAppSearchInterval()
    {
        $action = isset($_GET['ac']) ? strtolower(trim((string)$_GET['ac'])) : '';
        $keyword = isset($_GET['wd']) ? trim((string)$_GET['wd']) : '';
        if ($action !== 'detail' || $keyword === '') return;

        $cfg = get_addon_config('apptvhome');
        if (!is_array($cfg)) $cfg = array();
        $interval = isset($cfg['search_interval_seconds']) ? max(0, min(3600, intval($cfg['search_interval_seconds']))) : 5;
        if ($interval <= 0) return;

        $deviceKey = trim((string)request()->header('X-Device-Key'));
        $ip = method_exists(request(), 'ip') ? (string)request()->ip() : '';
        // APP requests use the stable anonymous device key; direct requests fall back to client IP.
        $identity = $deviceKey !== '' ? 'device:'.$deviceKey : 'ip:'.$ip;
        if ($identity === 'device:' || $identity === 'ip:') $identity .= 'unknown';
        list($allowed, $retryAfter) = $this->consumeSearchCooldown($identity, $interval);
        if ($allowed) return;

        http_response_code(429);
        header('Content-Type: application/json; charset=utf-8');
        header('Cache-Control: no-store');
        header('Retry-After: '.intval($retryAfter));
        echo json_encode(array(
            'code'=>429,
            'msg'=>'搜索过于频繁，请 '.$retryAfter.' 秒后再试。',
            'retry_after'=>intval($retryAfter)
        ), JSON_UNESCAPED_UNICODE | JSON_UNESCAPED_SLASHES);
        exit;
    }


    /**
     * Apply the APP's unified HTML email presentation without replacing
     * AppleCMS' native verification-code generation, throttling or delivery.
     * AppleCMS User::send_msg() reads these three template pairs from the
     * global email config immediately before calling mac_send_mail().
     */
    private function applyAppEmailTemplates()
    {
        if (!isset($GLOBALS['config']) || !is_array($GLOBALS['config'])) return;
        if (!isset($GLOBALS['config']['email']) || !is_array($GLOBALS['config']['email'])) return;
        if (!isset($GLOBALS['config']['email']['tpl']) || !is_array($GLOBALS['config']['email']['tpl'])) {
            $GLOBALS['config']['email']['tpl'] = array();
        }

        $shell = '<!doctype html><html><body style="margin:0;padding:0;background:#f3f5f8;font-family:Arial,Helvetica,sans-serif;color:#202633;">'
            . '<table role="presentation" width="100%" cellspacing="0" cellpadding="0" border="0" style="background:#f3f5f8;padding:32px 12px;"><tr><td align="center">'
            . '<table role="presentation" width="100%" cellspacing="0" cellpadding="0" border="0" style="max-width:560px;background:#ffffff;border:1px solid #e8ebf0;border-radius:12px;overflow:hidden;">'
            . '<tr><td style="padding:28px 32px 18px;border-bottom:1px solid #edf0f4;"><div style="font-size:20px;font-weight:700;letter-spacing:.3px;color:#202633;">YSMao</div><div style="margin-top:6px;font-size:12px;color:#8992a1;letter-spacing:1px;">ACCOUNT SECURITY</div></td></tr>'
            . '<tr><td style="padding:28px 32px 8px;font-size:16px;line-height:1.7;color:#303846;">{$intro}</td></tr>'
            . '<tr><td style="padding:12px 32px 8px;"><div style="padding:18px 12px;background:#f6f8fb;border:1px solid #edf0f4;border-radius:8px;text-align:center;font-size:32px;line-height:1.3;font-weight:700;letter-spacing:8px;color:#202633;">{$code}</div></td></tr>'
            . '<tr><td style="padding:10px 32px 4px;font-size:13px;line-height:1.8;color:#697386;">验证码有效期为 <strong style="color:#303846;">{$time} 分钟</strong>，请及时完成验证。</td></tr>'
            . '<tr><td style="padding:14px 32px 28px;font-size:12px;line-height:1.8;color:#929baa;">如果这不是您本人的操作，请忽略此邮件。请勿向任何人透露验证码。</td></tr>'
            . '<tr><td style="padding:16px 32px;background:#fafbfc;border-top:1px solid #edf0f4;font-size:11px;line-height:1.7;color:#a0a8b5;">此邮件由系统自动发送，请勿直接回复。<br>© YSMao</td></tr>'
            . '</table></td></tr></table></body></html>';

        $templates = array(
            'bind' => array('安全验证', '您正在进行账号安全验证，请使用以下验证码完成操作。'),
            'findpass' => array('密码重置验证', '您正在申请重置账号密码，请使用以下验证码继续操作。'),
            'reg' => array('邮箱注册验证', '欢迎使用 YSMao，请使用以下验证码完成邮箱注册。')
        );
        foreach ($templates as $key => $item) {
            $GLOBALS['config']['email']['tpl']['user_'.$key.'_title'] = 'YSMao - '.$item[0];
            $GLOBALS['config']['email']['tpl']['user_'.$key.'_body'] = str_replace('{$intro}', $item[1], $shell);
        }
    }

    public function appInit()
    {
        try {
            $searchPath = parse_url(isset($_SERVER['REQUEST_URI']) ? $_SERVER['REQUEST_URI'] : '', PHP_URL_PATH);
            if (is_string($searchPath) && preg_match('#/api\\.php/provide/vod/?$#i', $searchPath)) {
                $this->enforceAppSearchInterval();
            }
        } catch (Exception $e) {
            Log::record('apptvhome search rate limit: '.$e->getMessage(), 'error');
        }
        $uri = isset($_SERVER['REQUEST_URI']) ? $_SERVER['REQUEST_URI'] : '';
        // Only APP plugin endpoints receive the refreshed email template; CMS website mail remains untouched.
        if (strpos($uri, '/addons/apptvhome/') !== false || strpos($uri, 's=/addons/apptvhome/') !== false) {
            $this->applyAppEmailTemplates();
        }
        if (strpos($uri, '/addons/apptvhome/') !== false || strpos($uri, 's=/addons/apptvhome/') !== false) {
            \think\App::route(true);
        }

        // AppleCMS' public vod detail API includes raw play/download URLs.
        // Keep catalog/search metadata visible, but remove stream URLs unless
        // the request carries a valid CMS login and the account is authorized.
        $path = parse_url($uri, PHP_URL_PATH);
        $action = isset($_GET['ac']) ? strtolower(trim((string)$_GET['ac'])) : '';
        if (is_string($path) && preg_match('#/api\\.php/provide/vod/?$#i', $path) && $action === 'detail') {
            header('Cache-Control: private, no-store, max-age=0');
            header('Pragma: no-cache');

            $allowed = false;
            try {
                require_once __DIR__ . '/controller/Schema.php';
                \addons\apptvhome\controller\Schema::ensure();
                $userId = intval(cookie('user_id'));
                $userName = htmlspecialchars(urldecode(trim((string)cookie('user_name'))));
                $userCheck = htmlspecialchars(urldecode(trim((string)cookie('user_check'))));
                if ($userId > 0 && $userName !== '' && $userCheck !== '') {
                    $user = \think\Db::name('user')->where(array(
                        'user_id'=>$userId, 'user_name'=>$userName, 'user_status'=>1
                    ))->find();
                    if ($user) {
                        $expected = md5((string)$user['user_random'].'-'.(string)$user['user_name'].'-'.intval($user['user_id']).'-');
                        $deviceKey = trim((string)request()->header('X-Device-Key'));
                        $sessionToken = trim((string)request()->header('X-App-Session'));
                        $appSessionValid = true;
                        // Requests marked as APP traffic must pass the same server-side
                        // session check as protected plugin APIs. Browser CMS sessions
                        // without APP headers retain the site's normal playback behavior.
                        if ($deviceKey !== '' || $sessionToken !== '') {
                            $appSessionValid = false;
                            if ($deviceKey !== '' && $sessionToken !== '') {
                                $session = \think\Db::name('apptvhome_session')->where(array(
                                    'user_id'=>$userId,
                                    'token_hash'=>hash('sha256',$sessionToken),
                                    'status'=>1
                                ))->find();
                                $appSessionValid = false;
                                if ($session) {
                                    $sessionCreated = intval($session['created_at']);
                                    $sessionLastSeen = intval($session['last_seen']);
                                    if ($sessionCreated >= time()-90*86400 && $sessionLastSeen >= time()-30*86400) {
                                        $appSessionValid = true;
                                        if ($sessionLastSeen < time()-60) {
                                            \think\Db::name('apptvhome_session')
                                                ->where('id',intval($session['id']))
                                                ->update(array('last_seen'=>time()));
                                        }
                                    } else {
                                        \think\Db::name('apptvhome_session')
                                            ->where('id',intval($session['id']))
                                            ->update(array('status'=>0));
                                    }
                                }
                            }
                        }
                        if (hash_equals($expected, $userCheck) && $appSessionValid) {
                            $member = \think\Db::name('apptvhome_member')->where('user_id', $userId)->find();
                            $vipEnd = $member && isset($member['vip_expires_at']) ? intval($member['vip_expires_at']) : 0;
                            $experienceEnd = $member && isset($member['experience_expires_at']) ? intval($member['experience_expires_at']) : 0;
                            // Backward compatibility for accounts created before independent expiry fields.
                            if ($vipEnd <= 0 && $experienceEnd <= 0) {
                                $legacyEnd = isset($user['user_end_time']) ? intval($user['user_end_time']) : 0;
                                $legacyType = $member && isset($member['member_type']) ? (string)$member['member_type'] : 'vip';
                                if ($legacyType === 'experience') $experienceEnd = $legacyEnd;
                                else $vipEnd = $legacyEnd;
                            }
                            $isVip = $vipEnd > time();
                            $isExperience = !$isVip && $experienceEnd > time();
                            $cfg = get_addon_config('apptvhome');
                            if (!is_array($cfg)) $cfg = array();
                            if ($isVip) $allowed = true;
                            elseif ($isExperience) $allowed = isset($cfg['allow_experience_play']) && intval($cfg['allow_experience_play']) === 1;
                            else $allowed = isset($cfg['allow_nonmember_play']) && intval($cfg['allow_nonmember_play']) === 1;
                        }
                    }
                }
            } catch (Exception $e) {
                Log::record('apptvhome vod API authorization: '.$e->getMessage(), 'error');
                $allowed = false;
            }

            if (!$allowed) {
                ob_start(function ($output) {
                    $payload = json_decode($output, true);
                    if (!is_array($payload) || !isset($payload['list']) || !is_array($payload['list'])) {
                        return json_encode(array('code'=>0, 'msg'=>'请先登录或确认播放权限。', 'list'=>array()), JSON_UNESCAPED_UNICODE);
                    }
                    foreach ($payload['list'] as &$vod) {
                        if (is_array($vod)) {
                            unset($vod['vod_play_url'], $vod['vod_down_url']);
                        }
                    }
                    unset($vod);
                    return json_encode($payload, JSON_UNESCAPED_UNICODE | JSON_UNESCAPED_SLASHES);
                });
            }
        }
    }
}
