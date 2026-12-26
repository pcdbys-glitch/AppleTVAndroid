<?php
namespace addons\apptvhome\controller;

use think\addons\Controller;
use think\Db;
use think\Cache;

require_once __DIR__ . '/Schema.php';
require_once __DIR__ . '/UpdateSecurity.php';
require_once __DIR__ . '/MailTemplate.php';
require_once __DIR__ . '/UserValidateCompat.php';
require_once __DIR__ . '/MsgModelCompat.php';
require_once __DIR__ . '/MsgValidateCompat.php';

class Api extends Controller
{

    private function userModel()
    {
        return new \app\common\model\User();
    }

    /**
     * Record native AppleCMS email-code results without exposing recipients or codes.
     * Diagnostic-only: this never changes the native result or API response.
     */
    private function logNativeEmailResult($type, $result, $startedAt, $exception = null)
    {
        $entry = array(
            'type' => (string)$type,
            'duration_ms' => (int)round((microtime(true) - $startedAt) * 1000)
        );
        if ($exception instanceof \Throwable) {
            $entry['exception'] = get_class($exception);
            $entry['location'] = basename($exception->getFile()) . ':' . intval($exception->getLine());
            // ClassNotFoundException messages identify the missing class.
            // Keep the message in the existing diagnostic column, redacting email addresses.
            $exceptionMessage = (string)$exception->getMessage();
            $exceptionMessage = preg_replace('/[A-Z0-9._%+\-]+@[A-Z0-9.\-]+\.[A-Z]{2,}/i', '[email]', $exceptionMessage);
            $exceptionMessage = preg_replace('/[\x00-\x1F\x7F]/', ' ', $exceptionMessage);
            $entry['message'] = substr(trim($exceptionMessage), 0, 240);
        } else {
            $entry['code'] = is_array($result) && isset($result['code']) ? intval($result['code']) : null;
            $message = is_array($result) && isset($result['msg']) ? (string)$result['msg'] : '';
            $message = preg_replace('/[A-Z0-9._%+\-]+@[A-Z0-9.\-]+\.[A-Z]{2,}/i', '[email]', $message);
            $message = preg_replace('/(?<![0-9])[0-9]{4,8}(?![0-9])/', '[number]', $message);
            $entry['message'] = substr($message, 0, 240);
        }
        try {
            Schema::ensure();
            Db::name('apptvhome_email_diagnostic')->insert(array(
                'event_type' => substr((string)$type, 0, 32),
                'result_code' => isset($entry['code']) ? intval($entry['code']) : null,
                'message' => isset($entry['message']) ? substr((string)$entry['message'], 0, 240) : '',
                'duration_ms' => intval($entry['duration_ms']),
                'exception' => isset($entry['exception']) ? substr((string)$entry['exception'], 0, 120) : '',
                'location' => isset($entry['location']) ? substr((string)$entry['location'], 0, 160) : '',
                'created_at' => time()
            ));
            Db::name('apptvhome_email_diagnostic')->where('created_at','<',time()-30*86400)->delete();
        } catch (\Throwable $ignored) {
            // Diagnostics must never interfere with the native email flow.
        }
    }

    /** Apply the fixed first-version APP email design around native AppleCMS delivery. */
    private function callNativeEmail($type, $purpose, $recipient, $callback)
    {
        $startedAt = microtime(true);
        $emailConfigExists = isset($GLOBALS['config']['email']) && is_array($GLOBALS['config']['email']);
        $oldEmailConfig = $emailConfigExists ? $GLOBALS['config']['email'] : array();
        try {
            $map = array(
                'registration'=>array('native'=>'reg','label'=>'邮箱注册验证'),
                'email_bind'=>array('native'=>'bind','label'=>'绑定 / 更换邮箱'),
                'password_change'=>array('native'=>'findpass','label'=>'修改密码验证'),
                'password_reset'=>array('native'=>'findpass','label'=>'找回密码')
            );
            if (!isset($map[$purpose])) throw new \InvalidArgumentException('邮件类型无效。');
            $nativeFlag = $map[$purpose]['native'];
            if (!isset($GLOBALS['config']['email']) || !is_array($GLOBALS['config']['email'])) $GLOBALS['config']['email'] = array();
            if (!isset($GLOBALS['config']['email']['tpl']) || !is_array($GLOBALS['config']['email']['tpl'])) $GLOBALS['config']['email']['tpl'] = array();
            $GLOBALS['config']['email']['tpl']['user_'.$nativeFlag.'_title'] = \addons\apptvhome\controller\MailTemplate::subject($purpose);
            $GLOBALS['config']['email']['tpl']['user_'.$nativeFlag.'_body'] = \addons\apptvhome\controller\MailTemplate::body($purpose);

            $site = isset($GLOBALS['config']['site']) && is_array($GLOBALS['config']['site']) ? $GLOBALS['config']['site'] : array();
            $siteName = isset($site['site_name']) && trim((string)$site['site_name']) !== '' ? trim((string)$site['site_name']) : 'YSMao';
            $user = isset($GLOBALS['user']) && is_array($GLOBALS['user']) ? $GLOBALS['user'] : array();
            $username = isset($user['user_name']) && trim((string)$user['user_name']) !== '' ? (string)$user['user_name'] : '用户';
            \think\View::instance()->assign(array(
                'username'=>$username,'email'=>trim((string)$recipient),'site_name'=>$siteName,
                'intro'=>'您正在进行'.$map[$purpose]['label'].'，请使用邮件中的验证码完成操作。'
            ));
            $result = $callback();
            $this->logNativeEmailResult($type, $result, $startedAt);
            return $result;
        } catch (\Throwable $e) {
            $this->logNativeEmailResult($type, null, $startedAt, $e);
            throw $e;
        } finally {
            if ($emailConfigExists) $GLOBALS['config']['email'] = $oldEmailConfig;
            else unset($GLOBALS['config']['email']);
        }
    }


    /**
     * Atomically reserve the shared per-email cooldown. The cooldown timestamp is
     * committed only after SMTP reports success; failed sends release the lock.
     */
    private function reserveEmailSend($email, $cfg)
    {
        $interval = isset($cfg['email_send_interval']) ? max(0,min(3600,intval($cfg['email_send_interval']))) : 60;
        Schema::ensure();
        $key = hash('sha256', 'email_send:' . strtolower(trim((string)$email)));
        $token = hash('sha256', uniqid('', true) . mt_rand() . microtime(true));
        $now = time();
        $prefix = config('database.prefix');
        if (!is_string($prefix)) $prefix = 'mac_';
        $prefix = preg_replace('/[^a-zA-Z0-9_]/', '', $prefix);
        $table = chr(96).$prefix.'apptvhome_email_rate'.chr(96);
        Db::execute("INSERT IGNORE INTO ".$table." (email_hash,last_sent,reserved_until,reservation_token,updated_at) VALUES (?,0,0,'',?)", array($key,$now));
        Db::startTrans();
        try {
            $row = Db::name('apptvhome_email_rate')->where('email_hash',$key)->lock(true)->find();
            if (!$row) throw new \RuntimeException('email rate row unavailable');
            $lastSent = intval($row['last_sent']);
            $reservedUntil = intval($row['reserved_until']);
            if ($interval > 0 && $lastSent > 0 && $now < $lastSent + $interval) {
                $wait = max(1, $lastSent + $interval - $now);
                Db::commit();
                return array('ok'=>false,'retry_after'=>$wait);
            }
            if ($reservedUntil > $now && !empty($row['reservation_token'])) {
                Db::commit();
                return array('ok'=>false,'retry_after'=>min(5,max(1,$reservedUntil-$now)));
            }
            Db::name('apptvhome_email_rate')->where('email_hash',$key)->update(array(
                'reservation_token'=>$token,'reserved_until'=>$now+45,'updated_at'=>$now
            ));
            Db::commit();
            return array('ok'=>true,'token'=>$token,'key'=>$key,'interval'=>$interval);
        } catch (\Throwable $e) {
            Db::rollback();
            \think\Log::record('apptvhome email reservation failed: '.$e->getMessage(),'error');
            return array('ok'=>false,'retry_after'=>5,'error'=>true);
        }
    }

    private function finishEmailSend($reservation, $success)
    {
        if (empty($reservation['key']) || empty($reservation['token'])) return;
        $update = array('reservation_token'=>'','reserved_until'=>0,'updated_at'=>time());
        if ($success) $update['last_sent'] = time();
        Db::name('apptvhome_email_rate')->where('email_hash',$reservation['key'])
            ->where('reservation_token',$reservation['token'])->update($update);
    }

    /**
     * AppleCMS-compatible email delivery without its second, hard-coded five-minute
     * send throttle. Code generation, template rendering, msg persistence and
     * check_msg compatibility remain identical to the native model.
     */
    private function sendPluginEmail($email, $msgType)
    {
        $email = htmlspecialchars(urldecode(trim((string)$email)));
        $msgType = intval($msgType);
        if (!in_array($msgType,array(1,2,3),true) || $email === '') {
            return array('code'=>9001,'msg'=>lang('param_err'));
        }
        $flags = array(1=>array('des'=>lang('bind'),'flag'=>'bind'),2=>array('des'=>lang('findpass'),'flag'=>'findpass'),3=>array('des'=>lang('register'),'flag'=>'reg'));
        $flag = $flags[$msgType]['flag'];
        $code = mac_get_rndstr(6,'num');
        $emailConfig = isset($GLOBALS['config']['email']) && is_array($GLOBALS['config']['email']) ? $GLOBALS['config']['email'] : array();
        $tpl = isset($emailConfig['tpl']) && is_array($emailConfig['tpl']) ? $emailConfig['tpl'] : array();
        $title = isset($tpl['user_'.$flag.'_title']) ? $tpl['user_'.$flag.'_title'] : '';
        $body = isset($tpl['user_'.$flag.'_body']) ? $tpl['user_'.$flag.'_body'] : '';
        \think\View::instance()->assign(array('code'=>$code,'time'=>isset($emailConfig['time']) ? $emailConfig['time'] : 0));
        $title = \think\View::instance()->display($title);
        $body = \think\View::instance()->display($body);
        $sent = mac_send_mail($email,$title,$body);
        if (!is_array($sent) || !isset($sent['code']) || intval($sent['code']) !== 1) {
            return array('code'=>9009,'msg'=>lang('model/user/msg_send_err').'：'.(is_array($sent) && isset($sent['msg']) ? $sent['msg'] : lang('please_try_again')));
        }
        $data = array(
            'user_id'=>intval(isset($GLOBALS['user']['user_id']) ? $GLOBALS['user']['user_id'] : 0),
            'msg_type'=>$msgType,'msg_status'=>0,'msg_to'=>$email,'msg_code'=>$code,
            'msg_content'=>$body,'msg_time'=>time()
        );
        $saved = model('msg')->saveData($data);
        if (is_array($saved) && isset($saved['code']) && intval($saved['code']) > 1) {
            \think\Log::record('apptvhome email code sent but message record save failed: '.(isset($saved['msg']) ? $saved['msg'] : ''),'error');
        }
        return array('code'=>1,'msg'=>lang('model/user/msg_send_ok'));
    }

    private function deliverEmailCode($type, $purpose, $email, $msgType, $cfg)
    {
        $reservation = $this->reserveEmailSend($email,$cfg);
        if (empty($reservation['ok'])) {
            $wait = max(1,intval(isset($reservation['retry_after']) ? $reservation['retry_after'] : 5));
            return array('code'=>0,'msg'=>'验证码发送过于频繁，请 '.$wait.' 秒后再试。','retry_after'=>$wait);
        }
        try {
            $result = $this->callNativeEmail($type,$purpose,$email,function() use ($email,$msgType) {
                return $this->sendPluginEmail($email,$msgType);
            });
            $success = is_array($result) && isset($result['code']) && intval($result['code']) === 1;
            $this->finishEmailSend($reservation,$success);
            if (is_array($result)) {
                $result['retry_after'] = $success ? intval($reservation['interval']) : 0;
            }
            return $result;
        } catch (\Throwable $e) {
            $this->finishEmailSend($reservation,false);
            throw $e;
        }
    }

    /**
     * Enforce independent per-account and per-IP daily caps for password-code sends.
     * A zero setting disables only that dimension; counters are atomic fixed-day buckets.
     */
    private function checkPasswordCodeDailyLimit($purpose, $accountKey, $cfg)
    {
        $accountLimitKey = $purpose === 'password_change'
            ? 'password_change_account_daily_limit' : 'password_reset_account_daily_limit';
        $ipLimitKey = $purpose === 'password_change'
            ? 'password_change_ip_daily_limit' : 'password_reset_ip_daily_limit';
        $accountLimit = isset($cfg[$accountLimitKey]) ? max(0,intval($cfg[$accountLimitKey])) : 0;
        $ipLimit = isset($cfg[$ipLimitKey]) ? max(0,intval($cfg[$ipLimitKey])) : 0;
        if ($accountLimit > 0 && !$this->consumeRateLimit(
            'password_code_daily:'.$purpose.':account:'.$accountKey,$accountLimit,86400
        )) {
            return 'account';
        }
        if ($ipLimit > 0 && !$this->consumeRateLimit(
            'password_code_daily:'.$purpose.':ip:'.UpdateSecurity::clientIp(),$ipLimit,86400
        )) {
            return 'ip';
        }
        return '';
    }

    /** Normalize ThinkPHP query results across array and Collection versions. */
    private function rowsToArray($rows)
    {
        if (is_object($rows) && method_exists($rows, 'toArray')) {
            $rows = $rows->toArray();
        }
        return is_array($rows) ? $rows : array();
    }

    /** Resolve independent VIP and experience expiry timestamps. */
    private function memberEntitlements($userId, $user = null)
    {
        $userId = intval($userId);
        if (!is_array($user)) $user = Db::name('user')->where('user_id',$userId)->field('group_id,user_end_time')->find();
        $meta = Db::name('apptvhome_member')->where('user_id',$userId)->find();
        $vipEnd = $meta && isset($meta['vip_expires_at']) ? intval($meta['vip_expires_at']) : 0;
        $experienceEnd = $meta && isset($meta['experience_expires_at']) ? intval($meta['experience_expires_at']) : 0;
        if ($vipEnd <= 0 && $experienceEnd <= 0 && is_array($user)) {
            $legacyEnd = intval(isset($user['user_end_time']) ? $user['user_end_time'] : 0);
            $legacyType = $meta && isset($meta['member_type']) ? (string)$meta['member_type'] : 'vip';
            if ($legacyType === 'experience') $experienceEnd = $legacyEnd;
            else $vipEnd = $legacyEnd;
        }
        $now = time();
        $vipActive = $vipEnd > $now;
        $experienceActive = $experienceEnd > $now;
        $memberType = $vipActive ? 'vip' : ($experienceActive ? 'experience' : (($vipEnd > 0 || $experienceEnd > 0) ? 'expired' : 'none'));
        $effectiveEnd = $vipActive ? $vipEnd : ($experienceActive ? $experienceEnd : max($vipEnd,$experienceEnd));
        return array(
            'vip_expires_at'=>$vipEnd,'experience_expires_at'=>$experienceEnd,
            'vip_active'=>$vipActive,'experience_active'=>$experienceActive,
            'member_type'=>$memberType,'expires_at'=>$effectiveEnd,'meta'=>$meta
        );
    }

    /**
     * Atomically consume a fixed-window rate-limit bucket in MySQL.
     * Cache get/set counters are not atomic and can be raced by parallel requests.
     */
    private function consumeRateLimit($key, $limit, $windowSeconds)
    {
        Schema::ensure();
        $prefix = config('database.prefix');
        if (!is_string($prefix)) $prefix = 'mac_';
        $prefix = preg_replace('/[^a-zA-Z0-9_]/', '', $prefix);
        $table = chr(96) . $prefix . 'apptvhome_rate_limit' . chr(96);
        $now = time();
        $window = max(1, intval($windowSeconds));
        $windowStart = intval(floor($now / $window) * $window);
        $bucket = hash('sha256', (string)$key);
        Db::execute(
            "INSERT INTO ".$table." (bucket_key,window_start,hits,updated_at) VALUES (?,?,1,?)"
            ." ON DUPLICATE KEY UPDATE hits=IF(window_start<VALUES(window_start),1,"
            ." IF(window_start=VALUES(window_start),hits+1,hits)),"
            ." window_start=GREATEST(window_start,VALUES(window_start)),updated_at=VALUES(updated_at)",
            array($bucket,$windowStart,$now)
        );
        $row = Db::name('apptvhome_rate_limit')->where('bucket_key',$bucket)->find();
        if (is_object($row) && method_exists($row, 'toArray')) $row = $row->toArray();
        $hits = is_array($row) && isset($row['hits']) ? intval($row['hits']) : 0;
        if (mt_rand(1,200) === 1) {
            Db::name('apptvhome_rate_limit')->where('updated_at','<',$now-7*86400)->delete();
        }
        return $hits <= max(1,intval($limit));
    }

    /** Atomically allow one request per device in a rolling interval. */
    private function consumeIntervalLimit($key, $intervalSeconds)
    {
        Schema::ensure();
        $prefix = config('database.prefix');
        if (!is_string($prefix)) $prefix = 'mac_';
        $prefix = preg_replace('/[^a-zA-Z0-9_]/', '', $prefix);
        $table = chr(96).$prefix.'apptvhome_rate_limit'.chr(96);
        $now = time();
        $interval = max(1,intval($intervalSeconds));
        $bucket = hash('sha256',(string)$key);
        Db::execute(
            "INSERT INTO ".$table." (bucket_key,window_start,hits,updated_at) VALUES (?,?,1,?)"
            ." ON DUPLICATE KEY UPDATE "
            ."hits=IF(updated_at<=VALUES(updated_at)-?,1,hits+1),"
            ."window_start=IF(updated_at<=VALUES(updated_at)-?,VALUES(window_start),window_start),"
            ."updated_at=IF(updated_at<=VALUES(updated_at)-?,VALUES(updated_at),updated_at)",
            array($bucket,$now,$now,$interval,$interval,$interval)
        );
        $row = Db::name('apptvhome_rate_limit')->where('bucket_key',$bucket)->find();
        if (is_object($row) && method_exists($row,'toArray')) $row = $row->toArray();
        $hits = is_array($row) && isset($row['hits']) ? intval($row['hits']) : 0;
        $lastAllowedAt = is_array($row) && isset($row['updated_at']) ? intval($row['updated_at']) : $now;
        if ($hits <= 1) return array('allowed'=>true,'retry_after'=>0);
        return array('allowed'=>false,'retry_after'=>max(1,$interval-max(0,$now-$lastAllowedAt)));
    }

    private function clearRateLimit($key)
    {
        $bucket = hash('sha256', (string)$key);
        Db::name('apptvhome_rate_limit')->where('bucket_key',$bucket)->delete();
    }

    /**
     * Reserve one device registration slot before calling the AppleCMS user model.
     * A dedicated per-device lock row serializes requests even when no device row exists yet.
     */
    private function reserveDeviceRegistration($deviceKey, $userName, $maxAccounts)
    {
        $prefix = config('database.prefix');
        if (!is_string($prefix)) $prefix = 'mac_';
        $prefix = preg_replace('/[^a-zA-Z0-9_]/', '', $prefix);
        $lockTable = chr(96).$prefix.'apptvhome_registration_lock'.chr(96);
        $now = time();
        $token = hash('sha256', $deviceKey.'|'.$userName.'|'.uniqid('', true).'|'.mt_rand());

        Db::execute("INSERT IGNORE INTO ".$lockTable." (device_key,updated_at) VALUES (?,?)", array($deviceKey,$now));
        Db::startTrans();
        try {
            $lock = Db::name('apptvhome_registration_lock')->where('device_key',$deviceKey)->lock(true)->find();
            if (!$lock) throw new \RuntimeException('registration lock unavailable');
            Db::name('apptvhome_registration_reservation')
                ->where('device_key',$deviceKey)->where('status',0)->where('user_id',0)
                ->where('expires_at','<=',$now)->delete();
            $blocked = Db::name('apptvhome_device')->where('device_key',$deviceKey)->where('status',0)->count();
            if (intval($blocked) > 0) {
                Db::rollback();
                return array('ok'=>false,'msg'=>'此设备已被管理员限制注册，请联系管理员。');
            }
            $registered = intval(Db::name('apptvhome_registration')->where('device_key',$deviceKey)->count());
            $reserved = intval(Db::name('apptvhome_registration_reservation')
                ->where('device_key',$deviceKey)->where('status',0)->where('expires_at','>',$now)->count());
            if (intval($maxAccounts) > 0 && $registered + $reserved >= intval($maxAccounts)) {
                Db::rollback();
                return array('ok'=>false,'msg'=>'此设备注册账号数量已达到上限，请使用已有账号登录。');
            }
            Db::name('apptvhome_registration_reservation')->insert(array(
                'device_key'=>$deviceKey,'reservation_token'=>$token,'user_name'=>$userName,
                'user_id'=>0,'status'=>0,'created_at'=>$now,'expires_at'=>$now+900
            ));
            Db::name('apptvhome_registration_lock')->where('device_key',$deviceKey)->update(array('updated_at'=>$now));
            Db::commit();
            return array('ok'=>true,'token'=>$token);
        } catch (\Throwable $e) {
            Db::rollback();
            \think\Log::record('apptvhome registration reservation failed: '.$e->getMessage(),'error');
            return array('ok'=>false,'msg'=>'注册额度暂时无法确认，请稍后重试。');
        }
    }

    private function bindRegistrationReservation($token, $userName)
    {
        $user = Db::name('user')->where('user_name',$userName)->find();
        if (is_object($user) && method_exists($user, 'toArray')) $user = $user->toArray();
        // A successful CMS registration result is authoritative. If the immediate
        // user lookup is temporarily inconsistent, keep the reservation alive and
        // let registrationComplete safely match the authenticated username.
        $update = array('expires_at'=>2147483647);
        if (is_array($user) && isset($user['user_id']) && intval($user['user_id']) > 0) {
            $update['user_id'] = intval($user['user_id']);
        }
        $affected = Db::name('apptvhome_registration_reservation')->where('reservation_token',$token)
            ->where('status',0)->update($update);
        return intval($affected) > 0;
    }

    private function releaseRegistrationReservation($token)
    {
        if ($token !== '') Db::name('apptvhome_registration_reservation')
            ->where('reservation_token',$token)->where('status',0)->delete();
    }

    /**
     * Authenticate the CMS cookie directly against the user table.
     * This avoids the legacy model('User') / model('Group') loader path in
     * plugin requests while retaining AppleCMS' native user_check signature.
     */
    private function authFailure($check, $fallback = '请先登录。')
    {
        if (is_array($check) && isset($check['code']) && intval($check['code']) === 1409) {
            return json(array('code'=>1409,'msg'=>isset($check['msg']) ? $check['msg'] : '账号已在其他设备登录，当前登录状态已失效。'));
        }
        return json(array('code'=>1401,'msg'=>$fallback));
    }

    /** Revoke every APP session after a credential change. */
    private function revokeUserSessions($userId)
    {
        $userId = intval($userId);
        if ($userId > 0) {
            Db::name('apptvhome_session')->where('user_id',$userId)->where('status',1)
                ->update(array('status'=>0));
        }
    }

    private function currentUser($allowNoSession = false)
    {
        Schema::ensure();

        // APP API requests authenticate with the server-issued X-App-Session token.
        // Do not additionally require browser CMS cookies: the APP cookie jar may
        // not contain the native login cookies even when its APP session is valid.
        if (!$allowNoSession) {
            $sessionToken = trim((string)request()->header('X-App-Session'));
            if ($sessionToken === '') {
                $GLOBALS['user'] = array('user_id'=>0,'user_name'=>'游客');
                return array('code'=>1409,'msg'=>'登录会话已失效，请重新登录。');
            }
            $session = Db::name('apptvhome_session')->where(array(
                'token_hash'=>hash('sha256',$sessionToken),'status'=>1
            ))->find();
            if (!$session) {
                $GLOBALS['user'] = array('user_id'=>0,'user_name'=>'游客');
                return array('code'=>1409,'msg'=>'账号已在其他设备登录，当前登录状态已失效。');
            }

            // Expire abandoned credentials: 30 days idle or 90 days absolute lifetime.
            $sessionCreated = intval($session['created_at']);
            $sessionLastSeen = intval($session['last_seen']);
            if ($sessionCreated < time()-90*86400 || $sessionLastSeen < time()-30*86400) {
                Db::name('apptvhome_session')->where('id',intval($session['id']))->update(array('status'=>0));
                $GLOBALS['user'] = array('user_id'=>0,'user_name'=>'游客');
                return array('code'=>1409,'msg'=>'登录已过期，请重新登录。');
            }
            if ($sessionLastSeen < time()-60) {
                Db::name('apptvhome_session')->where('id',intval($session['id']))->update(array('last_seen'=>time()));
            }

            $userId = intval($session['user_id']);
            $info = Db::name('user')->where(array(
                'user_id'=>$userId,'user_status'=>1
            ))->find();
            if (!$info) {
                Db::name('apptvhome_session')->where('id',intval($session['id']))->update(array('status'=>0));
                $GLOBALS['user'] = array('user_id'=>0,'user_name'=>'游客');
                return array('code'=>1002,'msg'=>'登录状态已失效，请重新登录。');
            }
        } else {
            // Only sessionStart() may use this path. It bridges a native CMS
            // cookie login into a new server-controlled APP session.
            $userId = intval(cookie('user_id'));
            $userName = htmlspecialchars(urldecode(trim((string)cookie('user_name'))));
            $userCheck = htmlspecialchars(urldecode(trim((string)cookie('user_check'))));
            if ($userId < 1 || $userName === '' || $userCheck === '') {
                $GLOBALS['user'] = array('user_id'=>0,'user_name'=>'游客');
                return array('code'=>1001,'msg'=>'请先登录。');
            }
            $info = Db::name('user')->where(array(
                'user_id'=>$userId,'user_name'=>$userName,'user_status'=>1
            ))->find();
            if (!$info) {
                $GLOBALS['user'] = array('user_id'=>0,'user_name'=>'游客');
                return array('code'=>1002,'msg'=>'登录状态已失效，请重新登录。');
            }
            if (is_object($info) && method_exists($info, 'toArray')) $info = $info->toArray();
            $expected = md5((string)$info['user_random'].'-'.(string)$info['user_name'].'-'.intval($info['user_id']).'-');
            if (!hash_equals($expected, $userCheck)) {
                $GLOBALS['user'] = array('user_id'=>0,'user_name'=>'游客');
                return array('code'=>1003,'msg'=>'登录状态校验失败，请重新登录。');
            }
        }

        if (is_object($info) && method_exists($info, 'toArray')) $info = $info->toArray();
        $groupIds = array_values(array_unique(array_filter(array_map('intval', explode(',', (string)$info['group_id'])))));
        $groups = $groupIds ? Db::name('group')->where('group_id','in',$groupIds)->select() : array();
        $groupMap = array();
        foreach ($groups ?: array() as $group) {
            $group = is_object($group) && method_exists($group, 'toArray') ? $group->toArray() : $group;
            $groupMap[intval($group['group_id'])] = $group;
        }
        $info['groups'] = array_values($groupMap);
        $firstGroupId = $groupIds ? $groupIds[0] : 1;
        $info['group'] = isset($groupMap[$firstGroupId]) ? $groupMap[$firstGroupId] : array('group_id'=>$firstGroupId,'group_name'=>'普通用户');
        $GLOBALS['user'] = $info;
        return array('code'=>1,'msg'=>'ok','info'=>$info);
    }

    /** Start a server-controlled login session after native CMS cookie login. */
    public function sessionStart()
    {
        Schema::ensure();
        $check = $this->currentUser(true);
        if (!is_array($check) || intval($check['code']) !== 1) {
            return json(array('code'=>1401,'msg'=>'登录验证失败，请重新登录。'));
        }
        $userId = intval($check['info']['user_id']);
        $deviceKey = trim((string)$this->request->header('x-device-key',''));
        $deviceName = substr(trim((string)$this->request->post('device_name','')),0,120);
        $cfg = get_addon_config('apptvhome');
        $limit = is_array($cfg) && isset($cfg['max_concurrent_sessions'])
            ? max(0,min(100,intval($cfg['max_concurrent_sessions']))) : 2;
        try {
            $token = bin2hex(random_bytes(32));
        } catch (\Throwable $e) {
            return json(array('code'=>0,'msg'=>'无法创建登录会话，请稍后重试。'));
        }
        $now = time();
        Db::startTrans();
        try {
            // Serialize concurrent logins for the same account before pruning older sessions.
            Db::name('user')->where('user_id',$userId)->lock(true)->find();
            $memberMeta = Db::name('apptvhome_member')->where('user_id',$userId)->find();
            $deviceLimit = $memberMeta && isset($memberMeta['device_limit']) ? max(0,min(100,intval($memberMeta['device_limit']))) : 0;
            if ($deviceLimit > 0 && ($deviceKey === '' || strlen($deviceKey) > 128)) {
                Db::rollback();
                return json(array('code'=>0,'msg'=>'当前账号已设置设备数量限制，但客户端未提供有效设备标识，请更新APP后重试。'));
            }
            if ($deviceKey !== '' && strlen($deviceKey) <= 128) {
                $knownDevice = Db::name('apptvhome_device')->where('user_id',$userId)->where('device_key',$deviceKey)->lock(true)->find();
                $boundCount = intval(Db::name('apptvhome_device')->where('user_id',$userId)->where('status',1)->count());
                if (!$knownDevice && $deviceLimit > 0 && $boundCount >= $deviceLimit) {
                    Db::rollback();
                    return json(array('code'=>0,'msg'=>'此账号绑定设备数量已达到管理员设置的上限，请先联系管理员处理旧设备。','data'=>array('device_limit'=>$deviceLimit,'bound_devices'=>$boundCount)));
                }
                if ($knownDevice) {
                    Db::name('apptvhome_device')->where('id',intval($knownDevice['id']))->update(array('device_name'=>$deviceName,'last_seen'=>$now,'last_active'=>$now));
                } else {
                    Db::name('apptvhome_device')->insert(array('user_id'=>$userId,'device_key'=>$deviceKey,'device_name'=>$deviceName,'status'=>1,'first_seen'=>$now,'last_seen'=>$now,'last_active'=>$now));
                }
            }
            // Expire stale sessions before applying the concurrent-session limit;
            // otherwise an idle session can occupy a slot and evict a valid login.
            Db::name('apptvhome_session')->where('user_id',$userId)->where('status',1)
                ->where('created_at','<',$now-90*86400)->update(array('status'=>0));
            Db::name('apptvhome_session')->where('user_id',$userId)->where('status',1)
                ->where('last_seen','<',$now-30*86400)->update(array('status'=>0));
            Db::name('apptvhome_session')->insert(array(
                'user_id'=>$userId,'token_hash'=>hash('sha256',$token),
                'device_name'=>substr(trim((string)$this->request->post('device_name','')),0,120),
                'created_at'=>$now,'last_seen'=>$now,'status'=>1
            ));
            if ($limit > 0) {
                $active = Db::name('apptvhome_session')->where(array('user_id'=>$userId,'status'=>1))
                    ->order('created_at desc,id desc')->select();
                $active = $this->rowsToArray($active);
                foreach ($active as $index=>$row) {
                    if ($index >= $limit) {
                        Db::name('apptvhome_session')->where('id',intval($row['id']))->update(array('status'=>0));
                    }
                }
            }
            Db::commit();
        } catch (\Throwable $e) {
            Db::rollback();
            \think\Log::record('apptvhome session start: '.$e->getMessage(),'error');
            return json(array('code'=>0,'msg'=>'登录会话创建失败，请重试。'));
        }
        return json(array('code'=>1,'msg'=>'登录成功','data'=>array('token'=>$token,'max_sessions'=>$limit)));
    }

    public function sessionLogout()
    {
        $token = trim((string)request()->header('X-App-Session'));
        if ($token !== '') Db::name('apptvhome_session')->where('token_hash',hash('sha256',$token))->update(array('status'=>0));
        return json(array('code'=>1,'msg'=>'已退出登录。'));
    }

    public function index()
    {
        $cfg = get_addon_config('apptvhome');
        if (!is_array($cfg)) $cfg = array();
        $level = isset($cfg['recommend_level']) ? max(0, min(99, intval($cfg['recommend_level']))) : 9;
        $slideLimit = isset($cfg['slide_limit']) ? max(1, min(30, intval($cfg['slide_limit']))) : 8;
        $categoryLimit = isset($cfg['category_limit']) ? max(1, min(50, intval($cfg['category_limit']))) : 12;
        $cacheSeconds = isset($cfg['cache_seconds']) ? max(0, min(86400, intval($cfg['cache_seconds']))) : 600;
        // Scan active player identifiers, then apply the administrator's display-name mapping.
        $playerRemarks = array();
        try {
            $sourceRows = Db::name('vod')->where('vod_status', 1)->where('vod_play_from', '<>', '')->field('vod_play_from')->group('vod_play_from')->limit(500)->select();
            foreach ($sourceRows ?: array() as $sourceRow) {
                foreach (explode('$' . '$' . '$', (string)$sourceRow['vod_play_from']) as $source) {
                    $source = trim($source);
                    if ($source !== '' && !isset($playerRemarks[$source])) $playerRemarks[$source] = $source;
                }
            }
            $mappingText = isset($cfg['player_remarks']) ? (string)$cfg['player_remarks'] : '';
            foreach (preg_split('/\r?\n/', $mappingText) as $line) {
                $parts = explode('=', trim($line), 2);
                if (count($parts) === 2) {
                    $source = trim($parts[0]); $remark = trim($parts[1]);
                    if ($source !== '' && $remark !== '' && isset($playerRemarks[$source])) $playerRemarks[$source] = $remark;
                }
            }
            ksort($playerRemarks);
        } catch (\Throwable $e) {
            \think\Log::record('apptvhome api player scan: '.$e->getMessage(), 'error');
        }
        $cacheKey = 'apptvhome_v3_' . md5(json_encode(array($level, $slideLimit, $categoryLimit, isset($cfg['category_ids']) ? $cfg['category_ids'] : '', $playerRemarks, $cfg)));

        if ($cacheSeconds > 0) {
            $cached = Cache::get($cacheKey);
            if (is_array($cached)) {
                $now = time();
                foreach (array('splash_ad','popup_ad','preroll','pause_ad','home_banner','home_feed','detail_banner') as $adKey) {
                    $expiryKey = $adKey . '_expires_at';
                    $enabledKey = $adKey === 'preroll' ? 'preroll_enabled' : ($adKey === 'splash_ad' ? 'splash_ad_enabled' : ($adKey === 'popup_ad' ? 'popup_ad_enabled' : ($adKey . '_enabled')));
                    $expiresAt = isset($cached['config'][$expiryKey]) ? intval($cached['config'][$expiryKey]) : 0;
                    if ($expiresAt > 0 && $expiresAt <= $now && isset($cached['config'][$enabledKey])) $cached['config'][$enabledKey] = 0;
                }
                return json($cached);
            }
        }

        try {
            $categoryQuery = Db::name('type')->where('type_status', 1)->order('type_sort asc,type_id asc');
            $allCategories = $this->rowsToArray($categoryQuery->field('type_id,type_pid,type_name')->select());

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
                    'splash_duration' => isset($cfg['splash_duration']) ? max(1000, min(30000, intval($cfg['splash_duration']))) : 2200,
                    'splash_ad_enabled' => (isset($cfg['splash_ad_enabled']) ? intval($cfg['splash_ad_enabled']) : 0) && (empty($cfg['splash_ad_expires_at']) || intval($cfg['splash_ad_expires_at']) > time()) ? 1 : 0,
                    'splash_ad_expires_at' => isset($cfg['splash_ad_expires_at']) ? max(0,intval($cfg['splash_ad_expires_at'])) : 0,
                    'splash_media_type' => isset($cfg['splash_media_type']) ? (string)$cfg['splash_media_type'] : 'image',
                    'splash_video' => isset($cfg['splash_video']) ? (string)$cfg['splash_video'] : '',
                    'splash_skip_enabled' => isset($cfg['splash_skip_enabled']) ? intval($cfg['splash_skip_enabled']) : 1,
                    'splash_skip_after' => isset($cfg['splash_skip_after']) ? max(0,min(30,intval($cfg['splash_skip_after']))) : 5,
                    'splash_click_url' => isset($cfg['splash_click_url']) ? (string)$cfg['splash_click_url'] : '',
                    'ad_vip_free' => isset($cfg['ad_vip_free']) ? intval($cfg['ad_vip_free']) : 0,
                    'ad_svip_free' => isset($cfg['ad_svip_free']) ? intval($cfg['ad_svip_free']) : 1,
                    'splash_vip_free' => isset($cfg['splash_vip_free']) ? intval($cfg['splash_vip_free']) : 0,
                    'preroll_enabled' => (isset($cfg['preroll_enabled']) ? intval($cfg['preroll_enabled']) : 0) && (empty($cfg['preroll_expires_at']) || intval($cfg['preroll_expires_at']) > time()) ? 1 : 0,
                    'preroll_expires_at' => isset($cfg['preroll_expires_at']) ? max(0,intval($cfg['preroll_expires_at'])) : 0,
                    'preroll_media_type' => isset($cfg['preroll_media_type']) ? (string)$cfg['preroll_media_type'] : 'video',
                    'preroll_media_url' => isset($cfg['preroll_media_url']) ? (string)$cfg['preroll_media_url'] : '',
                    'preroll_click_url' => isset($cfg['preroll_click_url']) ? (string)$cfg['preroll_click_url'] : '',
                    'preroll_duration' => isset($cfg['preroll_duration']) ? max(1,min(300,intval($cfg['preroll_duration']))) : 15,
                    'preroll_skip_enabled' => isset($cfg['preroll_skip_enabled']) ? intval($cfg['preroll_skip_enabled']) : 1,
                    'preroll_skip_after' => isset($cfg['preroll_skip_after']) ? max(0,min(120,intval($cfg['preroll_skip_after']))) : 5,
                    'preroll_vip_free' => isset($cfg['preroll_vip_free']) ? intval($cfg['preroll_vip_free']) : 0,
                    'preroll_each_episode' => isset($cfg['preroll_each_episode']) ? intval($cfg['preroll_each_episode']) : 0,
                    'pause_ad_enabled' => (isset($cfg['pause_ad_enabled']) ? intval($cfg['pause_ad_enabled']) : 0) && (empty($cfg['pause_ad_expires_at']) || intval($cfg['pause_ad_expires_at']) > time()) ? 1 : 0,
                    'pause_ad_expires_at' => isset($cfg['pause_ad_expires_at']) ? max(0,intval($cfg['pause_ad_expires_at'])) : 0,
                    'pause_ad_media_type' => isset($cfg['pause_ad_media_type']) ? (string)$cfg['pause_ad_media_type'] : 'image',
                    'pause_ad_media_url' => isset($cfg['pause_ad_media_url']) ? (string)$cfg['pause_ad_media_url'] : '',
                    'pause_ad_delay' => isset($cfg['pause_ad_delay']) ? max(0,min(600,intval($cfg['pause_ad_delay']))) : 5,
                    'pause_ad_link' => isset($cfg['pause_ad_link']) ? (string)$cfg['pause_ad_link'] : '',
                    'pause_ad_vip_free' => isset($cfg['pause_ad_vip_free']) ? intval($cfg['pause_ad_vip_free']) : 0,
                    'pause_ad_frequency' => isset($cfg['pause_ad_frequency']) ? max(0,min(60,intval($cfg['pause_ad_frequency']))) : 1,
                    'popup_ad_enabled' => (isset($cfg['popup_ad_enabled']) ? intval($cfg['popup_ad_enabled']) : 0) && (empty($cfg['popup_ad_expires_at']) || intval($cfg['popup_ad_expires_at']) > time()) ? 1 : 0,
                    'popup_ad_expires_at' => isset($cfg['popup_ad_expires_at']) ? max(0,intval($cfg['popup_ad_expires_at'])) : 0,
                    'popup_ad_image' => isset($cfg['popup_ad_image']) ? (string)$cfg['popup_ad_image'] : '',
                    'popup_ad_click_url' => isset($cfg['popup_ad_click_url']) ? (string)$cfg['popup_ad_click_url'] : '',
                    'popup_ad_pages' => isset($cfg['popup_ad_pages']) ? (string)$cfg['popup_ad_pages'] : 'home,category',
                    'popup_ad_delay' => isset($cfg['popup_ad_delay']) ? max(0,min(60,intval($cfg['popup_ad_delay']))) : 3,
                    'popup_ad_daily_limit' => isset($cfg['popup_ad_daily_limit']) ? max(0,min(100,intval($cfg['popup_ad_daily_limit']))) : 2,
                    'popup_ad_cooldown_hours' => isset($cfg['popup_ad_cooldown_hours']) ? max(0,min(168,intval($cfg['popup_ad_cooldown_hours']))) : 12,
                    'popup_ad_vip_free' => isset($cfg['popup_ad_vip_free']) ? intval($cfg['popup_ad_vip_free']) : 1,
                    'home_banner_enabled' => (isset($cfg['home_banner_enabled']) ? intval($cfg['home_banner_enabled']) : 0) && (empty($cfg['home_banner_expires_at']) || intval($cfg['home_banner_expires_at']) > time()) ? 1 : 0,
                    'home_banner_expires_at' => isset($cfg['home_banner_expires_at']) ? max(0,intval($cfg['home_banner_expires_at'])) : 0,
                    'home_banner_image' => isset($cfg['home_banner_image']) ? (string)$cfg['home_banner_image'] : '',
                    'home_banner_link' => isset($cfg['home_banner_link']) ? (string)$cfg['home_banner_link'] : '',
                    'home_banner_vip_free' => isset($cfg['home_banner_vip_free']) ? intval($cfg['home_banner_vip_free']) : 0,
                    'home_feed_enabled' => (isset($cfg['home_feed_enabled']) ? intval($cfg['home_feed_enabled']) : 0) && (empty($cfg['home_feed_expires_at']) || intval($cfg['home_feed_expires_at']) > time()) ? 1 : 0,
                    'home_feed_expires_at' => isset($cfg['home_feed_expires_at']) ? max(0,intval($cfg['home_feed_expires_at'])) : 0,
                    'home_feed_image' => isset($cfg['home_feed_image']) ? (string)$cfg['home_feed_image'] : '',
                    'home_feed_link' => isset($cfg['home_feed_link']) ? (string)$cfg['home_feed_link'] : '',
                    'home_feed_vip_free' => isset($cfg['home_feed_vip_free']) ? intval($cfg['home_feed_vip_free']) : 0,
                    'feed_mode' => isset($cfg['feed_mode'])?($cfg['feed_mode']==='fixed'?'fixed':'random'):'random',
                    'feed_start' => isset($cfg['feed_start'])?max(1,intval($cfg['feed_start'])):8,
                    'feed_interval' => isset($cfg['feed_interval'])?max(1,intval($cfg['feed_interval'])):12,
                    'feed_max' => isset($cfg['feed_max'])?max(0,intval($cfg['feed_max'])):2,
                    'feed_home' => isset($cfg['feed_home'])?intval($cfg['feed_home']):1,
                    'feed_category' => isset($cfg['feed_category'])?intval($cfg['feed_category']):1,
                    'feed_search' => isset($cfg['feed_search'])?intval($cfg['feed_search']):1,
                    'detail_banner_enabled' => (isset($cfg['detail_banner_enabled']) ? intval($cfg['detail_banner_enabled']) : 0) && (empty($cfg['detail_banner_expires_at']) || intval($cfg['detail_banner_expires_at']) > time()) ? 1 : 0,
                    'detail_banner_expires_at' => isset($cfg['detail_banner_expires_at']) ? max(0,intval($cfg['detail_banner_expires_at'])) : 0,
                    'detail_banner_image' => isset($cfg['detail_banner_image']) ? (string)$cfg['detail_banner_image'] : '',
                    'detail_banner_link' => isset($cfg['detail_banner_link']) ? (string)$cfg['detail_banner_link'] : '',
                    'detail_banner_vip_free' => isset($cfg['detail_banner_vip_free']) ? intval($cfg['detail_banner_vip_free']) : 0,
                ),
                'categories' => array_values($roots),
                'all_categories' => array_values($visibleCategories),
                'featured' => $featured,
                'player_remarks' => $playerRemarks,
                'player_sources' => array_keys($playerRemarks),
            );
            if ($cacheSeconds > 0) Cache::set($cacheKey, $payload, $cacheSeconds);
            return json($payload);
        } catch (\Throwable $e) {
            \think\Log::record('apptvhome api: ' . $e->getMessage(), 'error');
            return json(array('code' => 0, 'msg' => '首页数据暂时不可用'));
        }
    }
    /**
     * Globally paginated category feed including every active descendant category.
     * The app requests one page per selected category; aggregation stays server-side.
     */
    public function categoryFeed()
    {
        $typeId = intval($this->request->get('type_id', 0));
        $page = max(1, intval($this->request->get('pg', 1)));
        $pageSize = max(1, min(240, intval($this->request->get('pagesize', 24))));
        if ($typeId <= 0) return json(array('code'=>0,'msg'=>'分类参数无效。','list'=>array()));

        try {
            $rows = $this->rowsToArray(Db::name('type')->where('type_status',1)->field('type_id,type_pid')->select());
            $children = array();
            $active = array();
            foreach ($rows as $row) {
                $id = intval($row['type_id']);
                $parent = intval($row['type_pid']);
                $active[$id] = true;
                if (!isset($children[$parent])) $children[$parent] = array();
                $children[$parent][] = $id;
            }
            if (!isset($active[$typeId])) return json(array('code'=>0,'msg'=>'分类不存在或已停用。','list'=>array()));

            $ids = array();
            $visited = array();
            $pending = array($typeId);
            while (!empty($pending)) {
                $current = array_shift($pending);
                if (isset($visited[$current])) continue;
                $visited[$current] = true;
                $ids[] = $current;
                foreach (isset($children[$current]) ? $children[$current] : array() as $childId) {
                    if (!isset($visited[$childId])) $pending[] = $childId;
                }
            }

            $total = intval(Db::name('vod')->where('vod_status',1)->where('type_id','in',$ids)->count());
            $pageCount = max(1, intval(ceil($total / $pageSize)));
            $page = min($page, $pageCount);
            $fields = 'vod_id,type_id,vod_name,vod_sub,vod_en,vod_status,vod_letter,vod_color,vod_tag,vod_class,vod_pic,vod_pic_thumb,vod_pic_slide,vod_actor,vod_director,vod_remarks,vod_blurb,vod_content,vod_year,vod_area,vod_lang,vod_time,vod_score,vod_hits,vod_hits_day,vod_hits_week,vod_hits_month,vod_duration,vod_play_from,vod_play_server,vod_play_note';
            $result = Db::name('vod')->where('vod_status',1)->where('type_id','in',$ids)
                ->order('vod_time desc,vod_id desc')
                ->limit(($page-1)*$pageSize,$pageSize)->field($fields)->select();
            return json(array(
                'code'=>1,'msg'=>'ok','page'=>$page,'pagecount'=>$pageCount,
                'limit'=>$pageSize,'total'=>$total,'list'=>$this->rowsToArray($result)
            ));
        } catch (\Throwable $e) {
            \think\Log::record('apptvhome categoryFeed: '.$e->getMessage(),'error');
            return json(array('code'=>0,'msg'=>'分类内容暂时不可用，请稍后重试。','list'=>array()));
        }
    }

    /** Search the active AppleCMS catalogue with a server-enforced per-device cooldown. */
    public function search()
    {
        $keyword = trim((string)$this->request->get('wd',''));
        if ($keyword === '') return json(array('code'=>1,'msg'=>'ok','page'=>1,'pagecount'=>1,'limit'=>20,'total'=>0,'list'=>array()));

        $cfg = get_addon_config('apptvhome');
        $cfg = is_array($cfg) ? $cfg : array();
        $interval = isset($cfg['search_interval_seconds']) ? max(0,min(3600,intval($cfg['search_interval_seconds']))) : 5;
        if ($interval > 0) {
            $deviceKey = trim((string)$this->request->header('x-device-key',''));
            if ($deviceKey === '' || strlen($deviceKey) > 128) {
                return json(array('code'=>0,'msg'=>'设备标识无效，无法执行搜索限制。','retry_after'=>0,'list'=>array()));
            }
            $gate = $this->consumeIntervalLimit('search:device:'.$deviceKey,$interval);
            if (empty($gate['allowed'])) {
                $retryAfter = max(1,intval($gate['retry_after']));
                if (!headers_sent()) {
                    http_response_code(429);
                    header('Retry-After: '.$retryAfter);
                    header('Cache-Control: no-store');
                }
                return json(array('code'=>0,'msg'=>'搜索过于频繁，请 '.$retryAfter.' 秒后再试。','retry_after'=>$retryAfter,'list'=>array()));
            }
        }

        $page = max(1,intval($this->request->get('pg',1)));
        $pageSize = max(1,min(60,intval($this->request->get('pagesize',20))));
        $like = '%'.$keyword.'%';
        try {
            $countQuery = Db::name('vod')->where('vod_status',1)
                ->where('vod_name|vod_en|vod_actor|vod_director','like',$like);
            $total = intval($countQuery->count());
            $pageCount = max(1,intval(ceil($total / $pageSize)));
            $page = min($page,$pageCount);
            $fields = 'vod_id,type_id,vod_name,vod_sub,vod_en,vod_status,vod_letter,vod_color,vod_tag,vod_class,vod_pic,vod_pic_thumb,vod_pic_slide,vod_actor,vod_director,vod_remarks,vod_blurb,vod_content,vod_year,vod_area,vod_lang,vod_time,vod_score,vod_hits,vod_hits_day,vod_hits_week,vod_hits_month,vod_duration,vod_play_from,vod_play_server,vod_play_note';
            $rows = Db::name('vod')->where('vod_status',1)
                ->where('vod_name|vod_en|vod_actor|vod_director','like',$like)
                ->order('vod_time desc,vod_id desc')
                ->limit(($page-1)*$pageSize,$pageSize)
                ->field($fields)->select();
            $list = $this->rowsToArray($rows);
            return json(array('code'=>1,'msg'=>'ok','page'=>$page,'pagecount'=>$pageCount,'limit'=>$pageSize,'total'=>$total,'search_interval_seconds'=>$interval,'list'=>$list));
        } catch (\Throwable $e) {
            \think\Log::record('apptvhome search: '.$e->getMessage(),'error');
            return json(array('code'=>0,'msg'=>'搜索服务暂时不可用，请稍后重试。','list'=>array()));
        }
    }

    /** Send a registration email code through the native AppleCMS message model. */
    public function sendRegistrationCode()
    {
        $cfg = get_addon_config('apptvhome');
        $cfg = is_array($cfg) ? $cfg : array();
        if (isset($cfg['app_registration_enabled']) && intval($cfg['app_registration_enabled']) !== 1) {
            return json(array('code'=>0,'msg'=>'APP暂未开放注册。'));
        }
        if (!isset($cfg['registration_email_enabled']) || intval($cfg['registration_email_enabled']) !== 1) {
            return json(array('code'=>0,'msg'=>'后台尚未开放邮箱注册。'));
        }
        $email = trim((string)$this->request->post('to',''));
        $username = trim((string)$this->request->post('username',''));
        if ($email === '' || !filter_var($email, FILTER_VALIDATE_EMAIL)) {
            return json(array('code'=>0,'msg'=>'请输入有效的邮箱地址。'));
        }
        $GLOBALS['user'] = array('user_id'=>0,'user_name'=>$username !== '' ? $username : '新用户');
        return json($this->deliverEmailCode('registration','registration',$email,3,$cfg));
    }



    /** Send an authenticated email-binding code through the native AppleCMS model. */
    public function sendBindEmailCode()
    {
        $check = $this->currentUser();
        if (!is_array($check) || intval($check['code']) !== 1) return $this->authFailure($check,'请先登录。');
        $email = trim((string)$this->request->post('to',''));
        if ($email === '' || !filter_var($email, FILTER_VALIDATE_EMAIL)) {
            return json(array('code'=>0,'msg'=>'请输入有效的新邮箱地址。'));
        }
        $GLOBALS['user'] = $check['info'];
        return json($this->deliverEmailCode('email_bind','email_bind',$email,1,get_addon_config('apptvhome') ?: array()));
    }



    public function sendPasswordCode()
    {
        $cfg = get_addon_config('apptvhome');
        $cfg = is_array($cfg) ? $cfg : array();
        if (!isset($cfg['password_change_verify_mode']) || $cfg['password_change_verify_mode'] !== 'email') {
            return json(array('code'=>0,'msg'=>'后台当前设置为旧密码验证。'));
        }
        $check = $this->currentUser();
        if (!is_array($check) || intval($check['code']) !== 1) return $this->authFailure($check,'请先登录。');
        $email = trim((string)(isset($check['info']['user_email']) ? $check['info']['user_email'] : ''));
        if ($email === '' || !filter_var($email, FILTER_VALIDATE_EMAIL)) {
            return json(array('code'=>0,'msg'=>'当前账号未绑定有效邮箱，请先绑定邮箱。'));
        }
        $userId = intval(isset($check['info']['user_id']) ? $check['info']['user_id'] : 0);
        $accountKey = $userId > 0 ? 'id:'.$userId : 'email:'.hash('sha256',strtolower($email));
        $dailyLimit = $this->checkPasswordCodeDailyLimit('password_change',$accountKey,$cfg);
        if ($dailyLimit === 'account') {
            return json(array('code'=>0,'msg'=>'该账号今日修改密码验证码申请次数已达上限，请明天再试。'));
        }
        if ($dailyLimit === 'ip') {
            return json(array('code'=>0,'msg'=>'当前网络今日修改密码验证码申请次数已达上限，请明天再试。'));
        }
        $GLOBALS['user'] = $check['info'];
        return json($this->deliverEmailCode('password_change','password_change',$email,2,$cfg));
    }



    /** Update only the authenticated user's nickname; never accepts a client-supplied user id. */
    /**
     * Request a password-reset code without requiring an authenticated session.
     * The account is resolved server-side and the code is sent only to its
     * already-bound email address; clients never choose the delivery address.
     */
    public function sendPasswordResetCode()
    {
        $cfg = get_addon_config('apptvhome');
        $cfg = is_array($cfg) ? $cfg : array();
        $interval = isset($cfg['email_send_interval']) ? max(0,min(3600,intval($cfg['email_send_interval']))) : 60;
        if (isset($cfg['password_reset_enabled']) && intval($cfg['password_reset_enabled']) !== 1) {
            return json(array('code'=>0,'msg'=>'当前暂未开放找回密码，请联系管理员。'));
        }
        $account = trim((string)$this->request->post('account',''));
        if ($account === '' || strlen($account) > 120) {
            return json(array('code'=>0,'msg'=>'请输入用户名或邮箱。'));
        }
        $user = Db::name('user')->where('user_name',$account)->find();
        if (!$user && filter_var($account, FILTER_VALIDATE_EMAIL)) {
            $user = Db::name('user')->where('user_email',$account)->find();
        }
        // Keep unknown-account responses non-enumerating. Do not claim that a
        // message was sent and do not start a cooldown when no delivery was attempted.
        if (!$user || intval(isset($user['user_status']) ? $user['user_status'] : 0) !== 1) {
            return json(array('code'=>1,'msg'=>'如果账号存在且已绑定有效邮箱，系统会发送验证码，请留意邮箱。','retry_after'=>0));
        }
        if (is_object($user) && method_exists($user, 'toArray')) $user = $user->toArray();
        $email = trim((string)(isset($user['user_email']) ? $user['user_email'] : ''));
        if ($email === '' || !filter_var($email, FILTER_VALIDATE_EMAIL)) {
            return json(array('code'=>0,'msg'=>'该账号未绑定可用邮箱，暂时无法发送验证码。','retry_after'=>0));
        }
        $resetUserId = intval(isset($user['user_id']) ? $user['user_id'] : 0);
        $accountKey = $resetUserId > 0
            ? 'id:'.$resetUserId : 'email:'.hash('sha256',strtolower($email));
        $dailyLimit = $this->checkPasswordCodeDailyLimit('password_reset',$accountKey,$cfg);
        if ($dailyLimit === 'account') {
            // Keep account-specific limits indistinguishable from the unknown-account response.
            return json(array('code'=>1,'msg'=>'如果账号存在且已绑定有效邮箱，系统会发送验证码，请留意邮箱。','retry_after'=>0));
        }
        if ($dailyLimit === 'ip') {
            return json(array('code'=>0,'msg'=>'当前网络今日找回密码验证码申请次数已达上限，请明天再试。','retry_after'=>0));
        }
        $GLOBALS['user'] = $user;
        $result = $this->deliverEmailCode('password_reset','password_reset',$email,2,$cfg);
        $sendCode = is_array($result) && isset($result['code']) ? intval($result['code']) : 0;
        $retryAfter = is_array($result) && isset($result['retry_after']) ? max(0,intval($result['retry_after'])) : 0;
        if ($sendCode !== 1) {
            // Return a user-safe failure instead of converting SMTP/rate-limit
            // errors into code=1. Preserve the actual retry duration for cooldown UI.
            $failure = is_array($result) ? trim((string)(isset($result['msg']) ? $result['msg'] : '')) : '';
            if ($failure === '' || preg_match('/(?i)(exception|sqlstate|fatal error|warning:|\\.php|\\/var\\/|\\/www\\/)/', $failure)) {
                $failure = '验证码发送失败，请检查邮箱服务配置后重试。';
            }
            return json(array('code'=>0,'msg'=>$failure,'retry_after'=>$retryAfter));
        }
        return json(array('code'=>1,'msg'=>'验证码发送请求已完成；如果账号已绑定该邮箱，请查收验证码。','retry_after'=>$retryAfter));
    }



    public function resetPassword()
    {
        $cfg = get_addon_config('apptvhome');
        $cfg = is_array($cfg) ? $cfg : array();
        if (isset($cfg['password_reset_enabled']) && intval($cfg['password_reset_enabled']) !== 1) {
            return json(array('code'=>0,'msg'=>'当前暂未开放找回密码，请联系管理员。'));
        }
        $account = trim((string)$this->request->post('account',''));
        $code = trim((string)$this->request->post('email_code',''));
        $newPassword = trim((string)$this->request->post('new_password',''));
        $confirmPassword = trim((string)$this->request->post('confirm_password',''));
        if ($account === '' || $code === '') return json(array('code'=>0,'msg'=>'请填写账号和邮箱验证码。'));
        if (strlen($newPassword) < 6) return json(array('code'=>0,'msg'=>'新密码至少需要6位。'));
        if ($newPassword !== $confirmPassword) return json(array('code'=>0,'msg'=>'两次输入的新密码不一致。'));
        $attemptKey = 'pwdreset:attempt:' . UpdateSecurity::clientIp() . '|' . strtolower($account);
        if (!$this->consumeRateLimit($attemptKey,12,900)) {
            return json(array('code'=>0,'msg'=>'验证码尝试次数过多，请稍后再试。'));
        }
        $user = Db::name('user')->where('user_name',$account)->find();
        if (!$user && filter_var($account, FILTER_VALIDATE_EMAIL)) {
            $user = Db::name('user')->where('user_email',$account)->find();
        }
        $email = $user && intval(isset($user['user_status']) ? $user['user_status'] : 0) === 1
            ? trim((string)(isset($user['user_email']) ? $user['user_email'] : '')) : '';
        if ($email === '' || !filter_var($email, FILTER_VALIDATE_EMAIL)) {
            return json(array('code'=>0,'msg'=>'账号、绑定邮箱或验证码不正确。'));
        }
        if (is_object($user) && method_exists($user, 'toArray')) $user = $user->toArray();
        // Match the user context used when the native code was created.
        $GLOBALS['user'] = is_array($user) ? $user : array('user_id'=>0,'user_name'=>'游客');
        $result = $this->userModel()->findpass_reset(array(
            'ac'=>'email','to'=>$email,'code'=>$code,
            'user_pwd'=>$newPassword,'user_pwd2'=>$confirmPassword
        ));
        if (is_array($result) && isset($result['code']) && intval($result['code']) === 1) {
            $this->clearRateLimit($attemptKey);
            $this->revokeUserSessions(intval($user['user_id']));
            return json($result);
        }
        return json(array('code'=>0,'msg'=>'账号、绑定邮箱或验证码不正确。'));
    }

    public function updateNickname()
    {
        header('Cache-Control: no-store, no-cache, must-revalidate, max-age=0');
        header('Pragma: no-cache');
        header('Expires: 0');
        $check = $this->currentUser();
        if (!is_array($check) || intval($check['code']) !== 1) return $this->authFailure($check,'请先登录。');
        $nickname = trim((string)$this->request->post('nickname', ''));
        if ($nickname === '') return json(array('code'=>0,'msg'=>'昵称不能为空。'));
        if (function_exists('mb_strlen')) $length = mb_strlen($nickname, 'UTF-8'); else $length = strlen($nickname);
        if ($length > 24 || preg_match('/[<>\x00-\x1F]/u', $nickname)) return json(array('code'=>0,'msg'=>'昵称不能超过24个字符或包含非法字符。'));
        $userId = intval($check['info']['user_id']);
        $updated = Db::name('user')->where('user_id', $userId)->update(array('user_nick_name'=>$nickname));
        if ($updated === false) return json(array('code'=>0,'msg'=>'昵称保存失败，请稍后重试。'));
        $saved = Db::name('user')->where('user_id', $userId)->field('user_nick_name')->find();
        $savedNickname = is_array($saved) && isset($saved['user_nick_name'])
            ? (string)$saved['user_nick_name'] : '';
        if ($savedNickname !== $nickname) return json(array('code'=>0,'msg'=>'昵称写入后校验失败，请稍后重试。'));
        return json(array('code'=>1,'msg'=>'昵称修改成功。','data'=>array('nickname'=>$savedNickname)));
    }

    public function changePassword()
    {
        $cfg = get_addon_config('apptvhome');
        $cfg = is_array($cfg) ? $cfg : array();
        $mode = isset($cfg['password_change_verify_mode']) && $cfg['password_change_verify_mode'] === 'email' ? 'email' : 'old';
        $check = $this->currentUser();
        if (!is_array($check) || intval($check['code']) !== 1) return $this->authFailure($check,'请先登录。');
        $info = $check['info'];
        $newPassword = trim((string)$this->request->post('new_password',''));
        $confirmPassword = trim((string)$this->request->post('confirm_password',''));
        if (strlen($newPassword) < 6) return json(array('code'=>0,'msg'=>'新密码至少需要6位。'));
        if ($newPassword !== $confirmPassword) return json(array('code'=>0,'msg'=>'两次输入的新密码不一致。'));
        if ($mode === 'email') {
            $email = trim((string)(isset($info['user_email']) ? $info['user_email'] : ''));
            if ($email === '') return json(array('code'=>0,'msg'=>'当前账号未绑定邮箱。'));
            $owner = Db::name('user')->where('user_email',$email)->field('user_id')->find();
            if (!$owner || intval($owner['user_id']) !== intval($info['user_id'])) {
                return json(array('code'=>0,'msg'=>'绑定邮箱与当前账号不匹配，请联系管理员。'));
            }
            $code = trim((string)$this->request->post('email_code',''));
            if ($code === '') return json(array('code'=>0,'msg'=>'请输入邮箱验证码。'));
            $attemptKey = 'pwdchange:attempt:' . UpdateSecurity::clientIp() . '|' . intval($info['user_id']);
            if (!$this->consumeRateLimit($attemptKey,10,900)) {
                return json(array('code'=>0,'msg'=>'验证码尝试次数过多，请稍后再试。'));
            }
            $res = $this->userModel()->findpass_reset(array(
                'ac'=>'email','to'=>$email,'code'=>$code,
                'user_pwd'=>$newPassword,'user_pwd2'=>$confirmPassword
            ));
            if (is_array($res) && isset($res['code']) && intval($res['code']) === 1) {
                $this->clearRateLimit($attemptKey);
                $this->revokeUserSessions(intval($info['user_id']));
            }
            return json($res);
        }
        $oldPassword = trim((string)$this->request->post('old_password',''));
        if ($oldPassword === '') return json(array('code'=>0,'msg'=>'请输入当前密码。'));
        $result = $this->userModel()->info(array(
            'user_pwd'=>$oldPassword,'user_pwd1'=>$newPassword,'user_pwd2'=>$confirmPassword
        ));
        if (is_array($result) && isset($result['code']) && intval($result['code']) === 1) {
            $this->revokeUserSessions(intval($info['user_id']));
        }
        return json($result);
    }

    public function member()
    {
        // Member profile is private and must never be served from a CDN/browser cache.
        header('Cache-Control: no-store, no-cache, must-revalidate, max-age=0');
        header('Pragma: no-cache');
        header('Expires: 0');
        Schema::ensure();
        $check = $this->currentUser();
        if (!is_array($check) || intval($check['code']) !== 1) {
            return $this->authFailure($check,'请先登录网站会员账号。');
        }
        $info = $check['info'];
        // Re-read profile fields for every member response to avoid stale user snapshots.
        // This makes the nickname returned after a fresh login match the CMS user table.
        $freshProfile = Db::name('user')->where('user_id', intval($info['user_id']))
            ->field('user_name,user_nick_name,user_email')->find();
        if (is_array($freshProfile)) $info = array_merge($info, $freshProfile);
        $groupIds = array_map('intval', explode(',', (string)(isset($info['group_id']) ? $info['group_id'] : '1')));
        $groupId = empty($groupIds) ? 1 : max($groupIds);
        $groupName = isset($info['group']['group_name']) ? $info['group']['group_name'] : '普通用户';
        $membership = $this->memberEntitlements(intval($info['user_id']),$info);
        $isVip = $membership['vip_active'];
        $memberType = $membership['member_type'];
        return json(array(
            'code' => 1,
            'msg' => 'ok',
            'data' => array(
                'is_login' => true,
                'is_vip' => $isVip,
                'user_id' => intval($info['user_id']),
                'user_name' => (string)$info['user_name'],
                'user_nick_name' => isset($info['user_nick_name']) ? (string)$info['user_nick_name'] : '',
                'user_email' => isset($info['user_email']) ? (string)$info['user_email'] : '',
                'group_id' => $groupId,
                'group_name' => (string)$groupName,
                'member_type' => (string)$memberType,
                'expires_at' => $membership['expires_at'],
                'vip_expires_at' => $membership['vip_expires_at'],
                'experience_expires_at' => $membership['experience_expires_at'],
                'is_experience' => $membership['experience_active'],
            ),
        ));
    }

    public function redeem()
    {
        Schema::ensure();
        $check = $this->currentUser();
        if (!is_array($check) || intval($check['code']) !== 1) return $this->authFailure($check,'请先登录。');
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
            $groups = $this->rowsToArray(Db::name('group')->where('group_status',1)->where('group_id','>',2)->order('group_id asc')->select());
            if (empty($groups)) { Db::rollback(); return json(array('code'=>0,'msg'=>'网站尚未配置可用的 VIP 会员组。')); }
            $membership = $this->memberEntitlements($userId,$user);
            $meta = $membership['meta'];
            $cardType = $card['card_type'] === 'experience' ? 'experience' : 'vip';
            if ($cardType === 'experience') {
                $newEnd = max($membership['experience_expires_at'],$now) + max(1,intval($card['days'])) * 86400;
                $experienceEnd = $newEnd;
                $vipEnd = $membership['vip_expires_at'];
            } else {
                $newEnd = max($membership['vip_expires_at'],$now) + max(1,intval($card['days'])) * 86400;
                $vipEnd = $newEnd;
                $experienceEnd = $membership['experience_expires_at'];
            }
            $groupIds = array_map('intval',explode(',',(string)$user['group_id']));
            $currentGroup = empty($groupIds) ? 1 : max($groupIds);
            $vipGroupId = $currentGroup > 2 ? $currentGroup : intval($groups[0]['group_id']);
            $effectiveEnd = max($vipEnd,$experienceEnd);
            $memberType = $vipEnd > $now ? 'vip' : ($experienceEnd > $now ? 'experience' : 'none');
            Db::name('user')->where('user_id',$userId)->update(array('group_id'=>$vipEnd > $now ? (string)$vipGroupId : '2','user_end_time'=>$vipEnd > $now ? $vipEnd : 0));
            $metaData = array('member_type'=>$memberType,'vip_expires_at'=>$vipEnd,'experience_expires_at'=>$experienceEnd,'updated_at'=>$now);
            if ($meta) Db::name('apptvhome_member')->where('user_id',$userId)->update($metaData);
            else Db::name('apptvhome_member')->insert(array_merge(array('user_id'=>$userId),$metaData));
            Db::name('apptvhome_card')->where('id',intval($card['id']))->setInc('used_count',1);
            Db::name('apptvhome_redeem')->insert(array(
                'card_id'=>intval($card['id']),'user_id'=>$userId,'card_code'=>$code,
                'card_type'=>$card['card_type'],'days'=>intval($card['days']),'expires_at'=>$newEnd,'created_at'=>$now
            ));
            Db::commit();
            return json(array('code'=>1,'msg'=>'兑换成功，会员期限已叠加。','data'=>array(
                'member_type'=>$memberType,'expires_at'=>$newEnd,'vip_expires_at'=>$vipEnd,'experience_expires_at'=>$experienceEnd,'days'=>intval($card['days'])
            )));
        } catch (\Throwable $e) {
            Db::rollback();
            \think\Log::record('apptvhome redeem: '.$e->getMessage(),'error');
            return json(array('code'=>0,'msg'=>'兑换失败，请稍后重试。'));
        }
    }

    public function redeemHistory()
    {
        Schema::ensure();
        $check = $this->currentUser();
        if (!is_array($check) || intval($check['code']) !== 1) return $this->authFailure($check,'请先登录。');
        $userId = intval($check['info']['user_id']);
        $rows = $this->rowsToArray(Db::name('apptvhome_redeem')->where('user_id',$userId)->order('id desc')->limit(100)->select());
        return json(array('code'=>1,'msg'=>'ok','data'=>$rows));
    }


    public function announcements()
    {
        if (!headers_sent()) {
            header('Cache-Control: no-store, no-cache, must-revalidate, max-age=0');
            header('Pragma: no-cache');
            header('Expires: 0');
        }
        Schema::ensure();
        $audience = 'nonmember';
        $userId = 0;
        $check = $this->currentUser();
        if (is_array($check) && intval($check['code']) === 1409 && intval(cookie('user_id')) > 0) return $this->authFailure($check);
        if (is_array($check) && intval($check['code']) === 1) {
            $info = $check['info']; $userId = intval($info['user_id']);
            $membership = $this->memberEntitlements($userId,$info);
            if ($membership['vip_active']) $audience = 'vip';
            elseif ($membership['experience_active']) $audience = 'experience';
        }
        $now = time();
        $rows = Db::name('apptvhome_notice')->where('status',1)->order('is_top desc,id desc')->limit(100)->select();
        $items = array();
        foreach ($rows ?: array() as $row) {
            if (intval($row['start_at']) > 0 && intval($row['start_at']) > $now) continue;
            if (intval($row['end_at']) > 0 && intval($row['end_at']) < $now) continue;
            $target = isset($row['audience']) ? $row['audience'] : 'all';
            if ($target !== 'all' && $target !== $audience) continue;
            $version = max(1,intval(isset($row['notice_version']) ? $row['notice_version'] : 1));
            $ack = $userId > 0 ? Db::name('apptvhome_notice_ack')->where(array('notice_id'=>intval($row['id']),'user_id'=>$userId))->find() : false;
            $ackVersion = $ack ? intval($ack['notice_version']) : 0;
            $nextPopupAt = $ack ? intval($ack['next_popup_at']) : 0;
            $force = intval(isset($row['force_popup']) ? $row['force_popup'] : 0) === 1;
            $items[] = array(
                'id'=>intval($row['id']),'title'=>(string)$row['title'],'content'=>(string)$row['content'],
                'card_code'=>(string)(isset($row['card_code']) ? $row['card_code'] : ''),
                'type'=>(string)$row['notice_type'],'is_top'=>intval($row['is_top']),
                'home_display'=>intval(isset($row['home_display']) ? $row['home_display'] : 1),
                'created_at'=>intval($row['created_at']),'force_popup'=>$force ? 1 : 0,
                'popup_interval'=>max(0,intval(isset($row['popup_interval']) ? $row['popup_interval'] : 0)),
                'notice_version'=>$version,
                'should_popup'=>($force && ($ackVersion !== $version || $nextPopupAt <= $now)) ? 1 : 0
            );
        }
        return json(array('code'=>1,'msg'=>'ok','data'=>$items));
    }

    public function acknowledgeAnnouncement()
    {
        Schema::ensure();
        $check = $this->currentUser();
        if (!is_array($check) || intval($check['code']) !== 1) return $this->authFailure($check,'请先登录后确认公告。');
        $userId = intval($check['info']['user_id']);
        $noticeId = intval($this->request->post('notice_id',0));
        $version = max(1,intval($this->request->post('notice_version',1)));
        $notice = Db::name('apptvhome_notice')->where(array('id'=>$noticeId,'status'=>1,'force_popup'=>1))->find();
        if (!$notice || intval($notice['notice_version']) !== $version) return json(array('code'=>0,'msg'=>'公告已更新，请刷新后重新确认。'));
        $interval = max(0,min(2592000,intval($notice['popup_interval'])));
        $now = time();
        $next = $interval === 0 ? 2147483647 : $now + $interval;
        Db::name('apptvhome_notice_ack')->where(array('notice_id'=>$noticeId,'user_id'=>$userId))->delete();
        Db::name('apptvhome_notice_ack')->insert(array(
            'notice_id'=>$noticeId,'user_id'=>$userId,'notice_version'=>$version,
            'acknowledged_at'=>$now,'next_popup_at'=>$next
        ));
        return json(array('code'=>1,'msg'=>'已确认','data'=>array('next_popup_at'=>$next)));
    }


    public function appConfig()
    {
        $cfg = get_addon_config('apptvhome');
        if (!is_array($cfg)) $cfg = array();
        $userCfg = isset($GLOBALS['config']['user']) && is_array($GLOBALS['config']['user']) ? $GLOBALS['config']['user'] : array();
        return json(array('code'=>1,'msg'=>'ok','data'=>array(
            'registration_enabled'=>isset($cfg['app_registration_enabled']) ? intval($cfg['app_registration_enabled']) : 1,
            'registration_email_enabled'=>isset($cfg['registration_email_enabled']) ? intval($cfg['registration_email_enabled']) : 1,
            'registration_username_enabled'=>isset($cfg['registration_username_enabled']) ? intval($cfg['registration_username_enabled']) : 0,
            'email_send_interval'=>isset($cfg['email_send_interval']) ? max(0,min(3600,intval($cfg['email_send_interval']))) : 60,
            'password_change_verify_mode'=>isset($cfg['password_change_verify_mode']) && $cfg['password_change_verify_mode'] === 'email' ? 'email' : 'old',
            'password_reset_enabled'=>isset($cfg['password_reset_enabled']) ? intval($cfg['password_reset_enabled']) : 1,
            'password_reset_send_interval'=>isset($cfg['email_send_interval']) ? max(0,min(3600,intval($cfg['email_send_interval']))) : 60, // Backward-compatible alias of the shared interval.
            'registration_gift_enabled'=>isset($cfg['registration_gift_enabled']) ? intval($cfg['registration_gift_enabled']) : 0,
            'registration_gift_days'=>isset($cfg['registration_gift_days']) ? intval($cfg['registration_gift_days']) : 3,
            'registration_gift_type'=>isset($cfg['registration_gift_type']) ? (string)$cfg['registration_gift_type'] : 'experience',
            'max_accounts_per_device'=>isset($cfg['max_accounts_per_device']) ? intval($cfg['max_accounts_per_device']) : 1,
            'max_concurrent_sessions'=>isset($cfg['max_concurrent_sessions']) ? max(0,intval($cfg['max_concurrent_sessions'])) : 2,
            'allow_nonmember_play'=>isset($cfg['allow_nonmember_play']) ? intval($cfg['allow_nonmember_play']) : 1,
            'allow_nonmember_download'=>isset($cfg['allow_nonmember_download']) ? intval($cfg['allow_nonmember_download']) : 0,
            'allow_nonmember_cast'=>isset($cfg['allow_nonmember_cast']) ? intval($cfg['allow_nonmember_cast']) : 1,
            'allow_experience_play'=>isset($cfg['allow_experience_play']) ? intval($cfg['allow_experience_play']) : 1,
            'allow_experience_download'=>isset($cfg['allow_experience_download']) ? intval($cfg['allow_experience_download']) : 0,
            'allow_experience_cast'=>isset($cfg['allow_experience_cast']) ? intval($cfg['allow_experience_cast']) : (isset($cfg['allow_nonmember_cast']) ? intval($cfg['allow_nonmember_cast']) : 1),
            'cms_email_registration'=>isset($userCfg['reg_email_sms']) ? intval($userCfg['reg_email_sms']) : 0,
            'cms_phone_registration'=>isset($userCfg['reg_phone_sms']) ? intval($userCfg['reg_phone_sms']) : 0,
            'cms_registration_open'=>isset($userCfg['reg_open']) ? intval($userCfg['reg_open']) : 1,
            'cms_user_status'=>isset($userCfg['status']) ? intval($userCfg['status']) : 1,
            'contact_email'=>isset($cfg['contact_email_enabled']) && intval($cfg['contact_email_enabled']) === 1 ? trim((string)(isset($cfg['contact_email']) ? $cfg['contact_email'] : '')) : '',
            'vip_avatar_enabled'=>isset($cfg['vip_avatar_enabled']) ? intval($cfg['vip_avatar_enabled']) : 1
        )));
    }


    /** Server-side authorization for protected app features. Guests are always denied. */
    public function checkPermission()
    {
        Schema::ensure();
        $feature = strtolower(trim((string)$this->request->get('feature', $this->request->post('feature', 'play'))));
        if (!in_array($feature, array('play','download','cast'), true)) return json(array('code'=>0,'msg'=>'无效的权限类型。','data'=>array('allowed'=>false)));
        $check = $this->currentUser();
        if (!is_array($check) || intval($check['code']) !== 1) {
            $code = is_array($check) && isset($check['code']) && intval($check['code']) === 1409 ? 1409 : 1401;
            $msg = $code === 1409 ? $check['msg'] : '请先登录。';
            return json(array('code'=>$code,'msg'=>$msg,'data'=>array('allowed'=>false)));
        }
        $info = $check['info'];
        $membership = $this->memberEntitlements(intval($info['user_id']),$info);
        $isVip = $membership['vip_active'];
        $isExperience = $membership['experience_active'];
        $memberType = $membership['member_type'];
        $cfg = get_addon_config('apptvhome');
        if (!is_array($cfg)) $cfg = array();
        if ($isVip) $allowed = true;
        else {
            $key = $feature === 'play' ? ($isExperience ? 'allow_experience_play' : 'allow_nonmember_play')
                : ($feature === 'download' ? ($isExperience ? 'allow_experience_download' : 'allow_nonmember_download') : ($isExperience ? 'allow_experience_cast' : 'allow_nonmember_cast'));
            $allowed = isset($cfg[$key]) ? intval($cfg[$key]) === 1 : false;
        }
        return json(array('code'=>1,'msg'=>$allowed ? '允许使用。' : '当前账号暂无此项权限。','data'=>array(
            'allowed'=>$allowed,'is_login'=>true,'is_vip'=>$isVip,'is_experience'=>$isExperience,'member_type'=>$memberType,
            'user_id'=>intval($info['user_id']),'expires_at'=>$membership['expires_at'],
            'vip_expires_at'=>$membership['vip_expires_at'],'experience_expires_at'=>$membership['experience_expires_at']
        )));
    }


    /** Return one atomic account and feature-permission snapshot for APP startup. */
    public function checkPermissions()
    {
        Schema::ensure();
        $check = $this->currentUser();
        if (!is_array($check) || intval($check['code']) !== 1) {
            $code = is_array($check) && isset($check['code']) && intval($check['code']) === 1409 ? 1409 : 1401;
            return json(array('code'=>$code,'msg'=>$code === 1409 ? $check['msg'] : '请先登录。','data'=>array(
                'is_login'=>false,'is_vip'=>false,'member_type'=>'none',
                'permissions'=>array('play'=>false,'download'=>false,'cast'=>false)
            )));
        }
        $info = $check['info'];
        $membership = $this->memberEntitlements(intval($info['user_id']),$info);
        $isVip = !empty($membership['vip_active']);
        $isExperience = !empty($membership['experience_active']);
        $cfg = get_addon_config('apptvhome');
        if (!is_array($cfg)) $cfg = array();
        $permissions = array();
        foreach (array('play','download','cast') as $feature) {
            if ($isVip) {
                $permissions[$feature] = true;
                continue;
            }
            if ($feature === 'play') $key = $isExperience ? 'allow_experience_play' : 'allow_nonmember_play';
            elseif ($feature === 'download') $key = $isExperience ? 'allow_experience_download' : 'allow_nonmember_download';
            else $key = $isExperience ? 'allow_experience_cast' : 'allow_nonmember_cast';
            $permissions[$feature] = isset($cfg[$key]) && intval($cfg[$key]) === 1;
        }
        return json(array('code'=>1,'msg'=>'ok','data'=>array(
            'is_login'=>true,'is_vip'=>$isVip,'is_experience'=>$isExperience,
            'member_type'=>$membership['member_type'],
            'expires_at'=>$membership['expires_at'],
            'vip_expires_at'=>$membership['vip_expires_at'],
            'experience_expires_at'=>$membership['experience_expires_at'],
            'permissions'=>$permissions
        )));
    }

    /** Record a small, authenticated app analytics event without affecting playback flows. */
    public function trackEvent()
    {
        if (!$this->request->isPost()) return json(array('code'=>0,'msg'=>'请求方式不正确。'));
        $check = $this->currentUser();
        if (!is_array($check) || intval($check['code']) !== 1) {
            return $this->authFailure($check,'请先登录。');
        }
        $info = $check['info'];
        $userId = intval($info['user_id']);
        $event = trim((string)$this->request->post('event',''));
        $allowed = array('active','play_start','play_error','ad_impression','ad_click');
        if (!in_array($event,$allowed,true)) return json(array('code'=>0,'msg'=>'统计事件无效。'));
        $vodId = max(0,intval($this->request->post('vod_id',0)));
        $source = trim(strip_tags((string)$this->request->post('source','')));
        $source = function_exists('mb_substr') ? mb_substr($source,0,64,'UTF-8') : substr($source,0,64);
        $slot = trim((string)$this->request->post('slot',''));
        if ((in_array($event,array('play_start','play_error'),true) && $vodId < 1) ||
            (($event === 'ad_impression' || $event === 'ad_click') &&
             !in_array($slot,array('splash','popup','preroll','pause','home_banner','home_feed','detail_banner'),true))) {
            return json(array('code'=>0,'msg'=>'统计参数不完整。'));
        }
        $now = time();
        $day = date('Y-m-d',$now);
        $eventKey = $event === 'active'
            ? hash('sha256','active:'.$userId.':'.$day)
            : hash('sha256',$event.':'.$userId.':'.$now.':'.uniqid('',true).':'.mt_rand());
        try {
            Db::name('apptvhome_stat_event')->insert(array(
                'event_type'=>$event,'event_key'=>$eventKey,'user_id'=>$userId,
                'vod_id'=>$vodId,'source'=>$source,'ad_slot'=>$slot,'created_at'=>$now
            ));
            $dimension = $event === 'active' ? 'users' :
                (in_array($event,array('play_start','play_error'),true) ? 'vod:'.$vodId :
                (($event === 'ad_impression' || $event === 'ad_click') ? $slot : ''));
            $daily = array('stat_day'=>$day,'event_type'=>$event,'dimension'=>$dimension);
            try {
                Db::name('apptvhome_stat_daily')->insert(array_merge($daily,array('event_count'=>1,'updated_at'=>$now)));
            } catch (\Exception $duplicate) {
                Db::name('apptvhome_stat_daily')->where($daily)->setInc('event_count');
                Db::name('apptvhome_stat_daily')->where($daily)->update(array('updated_at'=>$now));
            }
        } catch (\Exception $e) {
            // Duplicate active-day events are expected and intentionally ignored.
            if ($event !== 'active') \think\Log::record('apptvhome stat event: '.$e->getMessage(),'error');
        }
        return json(array('code'=>1,'msg'=>'ok'));
    }

    /** Return the CMS detail payload including stream URLs after server-side play authorization. */
    public function playDetail()
    {
        Schema::ensure();
        $check = $this->currentUser();
        if (!is_array($check) || intval($check['code']) !== 1) {
            return $this->authFailure($check,'请先登录后播放。');
        }
        $info = $check['info'];
        $membership = $this->memberEntitlements(intval($info['user_id']),$info);
        $cfg = get_addon_config('apptvhome');
        if (!is_array($cfg)) $cfg = array();
        if ($membership['vip_active']) {
            $allowed = true;
        } elseif ($membership['experience_active']) {
            $allowed = isset($cfg['allow_experience_play']) && intval($cfg['allow_experience_play']) === 1;
        } else {
            $allowed = isset($cfg['allow_nonmember_play']) && intval($cfg['allow_nonmember_play']) === 1;
        }
        if (!$allowed) {
            return json(array('code'=>0,'msg'=>'当前账号暂无在线播放权限。','list'=>array()));
        }
        $vodId = intval($this->request->get('vod_id',0));
        if ($vodId < 1) return json(array('code'=>0,'msg'=>'影片 ID 无效。','list'=>array()));
        $fields = 'vod_id,vod_name,vod_pic,vod_pic_slide,vod_level,vod_remarks,type_id,vod_en,vod_time,vod_play_from,vod_play_url,vod_content,vod_actor,vod_director,vod_year,vod_area,vod_lang,vod_score';
        $movie = Db::name('vod')->where('vod_id',$vodId)->where('vod_status',1)->field($fields)->find();
        if (is_object($movie) && method_exists($movie,'toArray')) $movie = $movie->toArray();
        if (!is_array($movie)) return json(array('code'=>0,'msg'=>'影片不存在或已下架。','list'=>array()));
        if (trim((string)(isset($movie['vod_play_url']) ? $movie['vod_play_url'] : '')) === '') {
            return json(array('code'=>0,'msg'=>'影片暂无可用播放数据。','list'=>array()));
        }
        return json(array('code'=>1,'msg'=>'ok','list'=>array($movie),'total'=>1,'page'=>1,'pagecount'=>1,'limit'=>1));
    }

    public function checkRegistration()
    {
        Schema::ensure();
        $cfg = get_addon_config('apptvhome');
        $cfg = is_array($cfg) ? $cfg : array();
        if (isset($cfg['app_registration_enabled']) && intval($cfg['app_registration_enabled']) !== 1) {
            return json(array('code'=>0,'msg'=>'APP暂未开放注册。'));
        }
        $registrationMode = strtolower(trim((string)$this->request->post('registration_mode','email')));
        if (!in_array($registrationMode, array('email','username'), true)) return json(array('code'=>0,'msg'=>'无效的注册方式。'));
        if ($registrationMode === 'email' && (!isset($cfg['registration_email_enabled']) || intval($cfg['registration_email_enabled']) !== 1)) {
            return json(array('code'=>0,'msg'=>'后台尚未开放邮箱注册。'));
        }
        if ($registrationMode !== 'email' && (!isset($cfg['registration_username_enabled']) || intval($cfg['registration_username_enabled']) !== 1)) {
            return json(array('code'=>0,'msg'=>'后台尚未开放原账号注册。'));
        }
        $deviceKey = trim((string)$this->request->post('device_key',''));
        if ($deviceKey === '' || strlen($deviceKey) > 128) return json(array('code'=>0,'msg'=>'设备标识无效，请重启APP后重试。'));
        $blocked = Db::name('apptvhome_device')->where('device_key',$deviceKey)->where('status',0)->count();
        if (intval($blocked) > 0) return json(array('code'=>0,'msg'=>'此设备已被管理员限制注册，请联系管理员。'));
        $max = isset($cfg['max_accounts_per_device']) ? intval($cfg['max_accounts_per_device']) : 1;
        if ($max <= 0) return json(array('code'=>1,'msg'=>'ok'));
        $count = intval(Db::name('apptvhome_registration')->where('device_key',$deviceKey)->count());
        $reserved = intval(Db::name('apptvhome_registration_reservation')->where('device_key',$deviceKey)
            ->where('status',0)->where('expires_at','>',$now = time())->count());
        if ($count + $reserved >= $max) return json(array('code'=>0,'msg'=>'此设备注册账号数量已达到上限，请使用已有账号登录。'));
        return json(array('code'=>1,'msg'=>'ok'));
    }

    /**
     * Route APP username registration through the plugin so device registration
     * rules are enforced server-side rather than relying on the client pre-check.
     */
    public function registerByUsername()
    {
        Schema::ensure();
        $cfg = get_addon_config('apptvhome');
        $cfg = is_array($cfg) ? $cfg : array();
        if (isset($cfg['app_registration_enabled']) && intval($cfg['app_registration_enabled']) !== 1) return json(array('code'=>0,'msg'=>'APP暂未开放注册。'));
        if (!isset($cfg['registration_username_enabled']) || intval($cfg['registration_username_enabled']) !== 1) return json(array('code'=>0,'msg'=>'后台尚未开放原账号注册。'));
        $deviceKey = trim((string)$this->request->post('device_key',''));
        if ($deviceKey === '' || strlen($deviceKey) > 128) return json(array('code'=>0,'msg'=>'设备标识无效，请重启APP后重试。'));
        if (intval(Db::name('apptvhome_device')->where('device_key',$deviceKey)->where('status',0)->count()) > 0) {
            return json(array('code'=>0,'msg'=>'此设备已被管理员限制注册，请联系管理员。'));
        }
        $maxAccounts = isset($cfg['max_accounts_per_device']) ? intval($cfg['max_accounts_per_device']) : 1;
        if ($maxAccounts > 0 && intval(Db::name('apptvhome_registration')->where('device_key',$deviceKey)->count()) >= $maxAccounts) {
            return json(array('code'=>0,'msg'=>'此设备注册账号数量已达到上限，请使用已有账号登录。'));
        }
        $cms = config('maccms');
        $userCfg = isset($cms['user']) && is_array($cms['user']) ? $cms['user'] : array();
        if (empty($userCfg['status']) || empty($userCfg['reg_open'])) return json(array('code'=>0,'msg'=>'网站暂未开放会员注册。'));
        $param = array(
            'user_name'=>trim((string)$this->request->post('user_name','')),
            'user_pwd'=>(string)$this->request->post('user_pwd',''),
            'user_pwd2'=>(string)$this->request->post('user_pwd2',''),
            'verify'=>'', 'uid'=>0, 'user_openid_qq'=>'', 'user_openid_weixin'=>'',
            'ac'=>'', 'to'=>'', 'code'=>''
        );
        if ($param['user_name'] === '' || $param['user_pwd'] === '' || $param['user_pwd2'] === '') {
            return json(array('code'=>0,'msg'=>'请填写完整的账号和密码。'));
        }
        $registrationIpLimit = isset($cfg['registration_ip_daily_limit']) ? max(0,min(1000,intval($cfg['registration_ip_daily_limit']))) : 20;
        if ($registrationIpLimit > 0 && !$this->consumeRateLimit('registration:ip:'.UpdateSecurity::clientIp(),$registrationIpLimit,86400)) {
            return json(array('code'=>0,'msg'=>'当前网络今日注册请求次数已达到上限，请明天再试。'));
        }
        $reservation = $this->reserveDeviceRegistration($deviceKey,$param['user_name'],$maxAccounts);
        if (empty($reservation['ok'])) return json(array('code'=>0,'msg'=>isset($reservation['msg']) ? $reservation['msg'] : '设备注册额度暂不可用。'));
        $reservationToken = $reservation['token'];
        $login = $this->currentUser();
        $GLOBALS['user'] = (is_array($login) && intval($login['code']) === 1)
            ? $login['info'] : array('user_id'=>0,'user_name'=>'游客');
        $oldVerify = isset($userCfg['reg_verify']) ? intval($userCfg['reg_verify']) : 0;
        $oldEmailSms = isset($userCfg['reg_email_sms']) ? intval($userCfg['reg_email_sms']) : 0;
        $oldPhoneSms = isset($userCfg['reg_phone_sms']) ? intval($userCfg['reg_phone_sms']) : 0;
        try {
            // Username-only APP registration must not enter the CMS email/phone OTP branch.
            // These are request-local config overrides; the persisted CMS settings stay unchanged.
            config('maccms.user.reg_verify', 0);
            config('maccms.user.reg_email_sms', 0);
            config('maccms.user.reg_phone_sms', 0);
            // Username-only registration does not send an email code.
            $result = $this->userModel()->register($param);
        } catch (\Throwable $e) {
            \think\Log::record('apptvhome username registration failed: '.$e->getMessage(),'error');
            $result = array('code'=>0,'msg'=>'注册处理异常，请稍后重试。');
        } finally {
            config('maccms.user.reg_verify', $oldVerify);
            config('maccms.user.reg_email_sms', $oldEmailSms);
            config('maccms.user.reg_phone_sms', $oldPhoneSms);
        }
        $registrationSucceeded = is_array($result) && isset($result['code']) && intval($result['code']) === 1;
        if ($registrationSucceeded) $this->bindRegistrationReservation($reservationToken,$param['user_name']);
        else $this->releaseRegistrationReservation($reservationToken);
        return json($result);
    }

    /**
     * Email OTP is the app's verification challenge. Skip only the CMS image
     * captcha (not the email OTP); all native AppleCMS registration checks remain.
     */
    public function registerByEmail()
    {
        Schema::ensure();
        $cfg = get_addon_config('apptvhome');
        $cfg = is_array($cfg) ? $cfg : array();
        if (isset($cfg['app_registration_enabled']) && intval($cfg['app_registration_enabled']) !== 1) return json(array('code'=>0,'msg'=>'APP暂未开放注册。'));
        if (!isset($cfg['registration_email_enabled']) || intval($cfg['registration_email_enabled']) !== 1) return json(array('code'=>0,'msg'=>'后台尚未开放邮箱注册。'));
        $deviceKey = trim((string)$this->request->post('device_key',''));
        if ($deviceKey === '' || strlen($deviceKey) > 128) return json(array('code'=>0,'msg'=>'设备标识无效，请重启APP后重试。'));
        $blockedDevice = Db::name('apptvhome_device')->where('device_key',$deviceKey)->where('status',0)->count();
        if (intval($blockedDevice) > 0) return json(array('code'=>0,'msg'=>'此设备已被管理员限制注册，请联系管理员。'));
        $maxAccounts = isset($cfg['max_accounts_per_device']) ? intval($cfg['max_accounts_per_device']) : 1;
        if ($maxAccounts > 0) {
            $registeredCount = Db::name('apptvhome_registration')->where('device_key',$deviceKey)->count();
            if (intval($registeredCount) >= $maxAccounts) return json(array('code'=>0,'msg'=>'此设备注册账号数量已达到上限，请使用已有账号登录。'));
        }
        $cms = config('maccms');
        $userCfg = isset($cms['user']) && is_array($cms['user']) ? $cms['user'] : array();
        if (empty($userCfg['status']) || empty($userCfg['reg_open'])) return json(array('code'=>0,'msg'=>'网站暂未开放会员注册。'));
        if (empty($userCfg['reg_email_sms']) || !empty($userCfg['reg_phone_sms'])) return json(array('code'=>0,'msg'=>'请在 AppleCMS 后台启用邮箱验证码注册，并关闭手机验证码注册。'));
        $param = array(
            'user_name'=>trim((string)$this->request->post('user_name','')),
            'user_pwd'=>(string)$this->request->post('user_pwd',''),
            'user_pwd2'=>(string)$this->request->post('user_pwd2',''),
            'verify'=>'', 'uid'=>0, 'user_openid_qq'=>'', 'user_openid_weixin'=>'',
            'ac'=>'email', 'to'=>trim((string)$this->request->post('email','')),
            'code'=>trim((string)$this->request->post('code',''))
        );
        if ($param['to'] === '' || !filter_var($param['to'], FILTER_VALIDATE_EMAIL) || $param['code'] === '') return json(array('code'=>0,'msg'=>'邮箱地址或验证码格式不正确。'));
        $registrationIpLimit = isset($cfg['registration_ip_daily_limit']) ? max(0,min(1000,intval($cfg['registration_ip_daily_limit']))) : 20;
        if ($registrationIpLimit > 0 && !$this->consumeRateLimit('registration:ip:'.UpdateSecurity::clientIp(),$registrationIpLimit,86400)) {
            return json(array('code'=>0,'msg'=>'当前网络今日注册请求次数已达到上限，请明天再试。'));
        }
        // Reserve the device slot before creating the CMS account, using the same
        // serialized quota check as username registration.
        $reservation = $this->reserveDeviceRegistration($deviceKey,$param['user_name'],$maxAccounts);
        if (empty($reservation['ok'])) return json(array('code'=>0,'msg'=>isset($reservation['msg']) ? $reservation['msg'] : '设备注册额度暂不可用。'));
        $reservationToken = $reservation['token'];
        // Core registration verification reads the current visitor from this global.
        // Plugin controllers do not run the normal index Base::label_user() hook.
        $login = $this->currentUser();
        $GLOBALS['user'] = (is_array($login) && intval($login['code']) === 1)
            ? $login['info'] : array('user_id'=>0,'user_name'=>'游客');
        $oldVerify = isset($userCfg['reg_verify']) ? intval($userCfg['reg_verify']) : 0;
        try {
            config('maccms.user.reg_verify', 0);
            $result = $this->userModel()->register($param);
        } catch (\Throwable $e) {
            $diagnosticId = 'REG-' . date('YmdHis') . '-' . mt_rand(1000,9999);
            // Avoid writing exception traces or submitted data into a potentially web-readable runtime directory.
            $diagnosticText = '['.date('Y-m-d H:i:s').'] apptvhome email registration ['.$diagnosticId.']'
                .' type='.get_class($e)
                .' file='.basename($e->getFile()).':'.$e->getLine().PHP_EOL.PHP_EOL;
            $diagnosticDir = rtrim(sys_get_temp_dir(), '/\\').DIRECTORY_SEPARATOR.'apptvhome-'.substr(hash('sha256', defined('ROOT_PATH') ? ROOT_PATH : __DIR__), 0, 16);
            $diagnosticSaved = false;
            try {
                if (!is_dir($diagnosticDir)) @mkdir($diagnosticDir, 0755, true);
                if (is_dir($diagnosticDir) && is_writable($diagnosticDir)) {
                    $written = @file_put_contents(
                        $diagnosticDir.DIRECTORY_SEPARATOR.'apptvhome-registration-errors.log',
                        $diagnosticText,
                        FILE_APPEND | LOCK_EX
                    );
                    $diagnosticSaved = ($written !== false);
                }
            } catch (\Throwable $writeError) {
                $diagnosticSaved = false;
            }
            try {
                \think\Log::record($diagnosticText, 'error');
            } catch (\Throwable $logError) {
                // The direct runtime/temp log above is the primary diagnostic.
            }
            $result = array('code'=>0,'msg'=>'注册处理异常，编号 '.$diagnosticId.'。'.($diagnosticSaved ? '诊断信息已安全记录，请查看 PHP 临时目录中的插件诊断日志。' : '诊断日志写入失败，请检查服务器临时目录权限。'));
        } finally {
            config('maccms.user.reg_verify', $oldVerify);
        }
        $registrationSucceeded = is_array($result) && isset($result['code']) && intval($result['code']) === 1;
        if ($registrationSucceeded) $this->bindRegistrationReservation($reservationToken,$param['user_name']);
        else $this->releaseRegistrationReservation($reservationToken);
        return json($result);
    }

    public function registrationComplete()
    {
        Schema::ensure();
        $check = $this->currentUser();
        if (!is_array($check) || intval($check['code']) !== 1) return $this->authFailure($check,'请先登录。');
        $info = $check['info']; $userId = intval($info['user_id']);
        $deviceKey = trim((string)$this->request->post('device_key',''));
        $deviceName = trim((string)$this->request->post('device_name',''));
        if ($deviceKey === '' || strlen($deviceKey) > 128) return json(array('code'=>0,'msg'=>'设备标识无效。'));
        $cfg = get_addon_config('apptvhome'); $cfg = is_array($cfg) ? $cfg : array();
        $existing = Db::name('apptvhome_registration')->where('user_id',$userId)->find();
        if ($existing) {
            // 已完成注册的账号重新登录，不再受“同设备注册账号数”限制；
            // 禁用状态只针对当前账号与当前设备的绑定关系。
            $device = Db::name('apptvhome_device')->where('user_id',$userId)->where('device_key',$deviceKey)->find();
            $now = time();
            // A device blacklist only blocks new registrations. It must not lock
            // an existing account out or silently clear the administrator's block.
            if ($device && intval($device['status']) === 1) {
                Db::name('apptvhome_device')->where('id',intval($device['id']))->update(array('device_name'=>$deviceName,'last_seen'=>$now));
            } elseif (!$device) {
                Db::name('apptvhome_device')->insert(array('user_id'=>$userId,'device_key'=>$deviceKey,'device_name'=>$deviceName,'status'=>1,'first_seen'=>$now,'last_seen'=>$now));
            }
            return json(array('code'=>1,'msg'=>'账号设备信息已更新。','data'=>array('gift_days'=>intval($existing['gift_days']))));
        }
        // 只有尚未完成注册的新账号才检查该设备的注册账号数量上限。
        $blocked = Db::name('apptvhome_device')->where('device_key',$deviceKey)->where('status',0)->count();
        if (intval($blocked) > 0) return json(array('code'=>0,'msg'=>'此设备已被管理员限制注册，请联系管理员。'));
        $max = isset($cfg['max_accounts_per_device']) ? intval($cfg['max_accounts_per_device']) : 1;
        $deviceCount = Db::name('apptvhome_registration')->where('device_key',$deviceKey)->count();
        if ($max > 0 && intval($deviceCount) >= $max) return json(array('code'=>0,'msg'=>'此设备注册账号数量已达到上限。'));
        $now = time(); $giftDays = 0;
        Db::startTrans();
        try {
            // Lock the persistent per-device row created by the pre-registration reservation.
            $registrationLock = Db::name('apptvhome_registration_lock')->where('device_key',$deviceKey)->lock(true)->find();
            if (!$registrationLock) { Db::rollback(); return json(array('code'=>0,'msg'=>'注册预留已失效，请重新注册。')); }
            $reservation = Db::name('apptvhome_registration_reservation')
                ->where('device_key',$deviceKey)->where('user_id',$userId)->where('status',0)
                ->where('expires_at','>',$now)->lock(true)->find();
            if (!$reservation) {
                $reservation = Db::name('apptvhome_registration_reservation')
                    ->where('device_key',$deviceKey)->where('user_name',(string)$info['user_name'])
                    ->where('status',0)->where('expires_at','>',$now)->lock(true)->find();
            }
            if (!$reservation) { Db::rollback(); return json(array('code'=>0,'msg'=>'注册预留已失效，请重新注册。')); }
            $lockedDeviceRows = Db::name('apptvhome_device')->where('device_key',$deviceKey)->lock(true)->select();
            if (is_object($lockedDeviceRows) && method_exists($lockedDeviceRows, 'toArray')) $lockedDeviceRows = $lockedDeviceRows->toArray();
            $lockedDeviceRows = is_array($lockedDeviceRows) ? $lockedDeviceRows : array();
            foreach ($lockedDeviceRows as $lockedDevice) {
                if (intval($lockedDevice['status']) === 0) {
                    Db::rollback();
                    return json(array('code'=>0,'msg'=>'此设备已被管理员限制注册，请联系管理员。'));
                }
            }
            // Only first-time account registrations consume this quota. Existing
            // account logins may add device telemetry rows and must not count.
            $lockedCount = intval(Db::name('apptvhome_registration')->where('device_key',$deviceKey)->count());
            $otherReservations = intval(Db::name('apptvhome_registration_reservation')
                ->where('device_key',$deviceKey)->where('status',0)->where('expires_at','>',$now)
                ->where('id','<>',intval($reservation['id']))->count());
            if ($max > 0 && $lockedCount + $otherReservations + 1 > $max) {
                Db::rollback();
                return json(array('code'=>0,'msg'=>'此设备注册账号数量已达到上限。'));
            }
            $user = Db::name('user')->where('user_id',$userId)->lock(true)->find();
            if (!$user) { Db::rollback(); return json(array('code'=>0,'msg'=>'用户不存在。')); }
            $memberMeta = Db::name('apptvhome_member')->where('user_id',$userId)->find();
            // 账号设备数量限制已停用，不再因设备绑定数量阻止注册完成。
            $existingDevice = Db::name('apptvhome_device')->where('user_id',$userId)->where('device_key',$deviceKey)->find();
            $giftEnabled = isset($cfg['registration_gift_enabled']) && intval($cfg['registration_gift_enabled']) === 1;
            $giftDays = $giftEnabled ? max(0,min(365,intval(isset($cfg['registration_gift_days']) ? $cfg['registration_gift_days'] : 3))) : 0;
            if ($giftDays > 0) {
                $groups = $this->rowsToArray(Db::name('group')->where('group_status',1)->where('group_id','>',2)->order('group_id asc')->select());
                if (empty($groups)) { Db::rollback(); return json(array('code'=>0,'msg'=>'未配置可用的会员组，无法发放注册奖励。')); }
                $membership = $this->memberEntitlements($userId,$user);
                $giftType = (isset($cfg['registration_gift_type']) && $cfg['registration_gift_type'] === 'vip') ? 'vip' : 'experience';
                $vipEnd = $membership['vip_expires_at'];
                $experienceEnd = $membership['experience_expires_at'];
                if ($giftType === 'vip') $vipEnd = max($vipEnd,$now) + $giftDays * 86400;
                else $experienceEnd = max($experienceEnd,$now) + $giftDays * 86400;
                $gids = array_map('intval',explode(',',(string)$user['group_id']));
                $groupId = (!empty($gids) && max($gids)>2) ? max($gids) : intval($groups[0]['group_id']);
                $effectiveEnd = max($vipEnd,$experienceEnd);
                $memberType = $vipEnd > $now ? 'vip' : 'experience';
                Db::name('user')->where('user_id',$userId)->update(array('group_id'=>$vipEnd > $now ? (string)$groupId : '2','user_end_time'=>$vipEnd > $now ? $vipEnd : 0));
                $metaData = array('member_type'=>$memberType,'vip_expires_at'=>$vipEnd,'experience_expires_at'=>$experienceEnd,'updated_at'=>$now);
                if ($membership['meta']) Db::name('apptvhome_member')->where('user_id',$userId)->update($metaData);
                else Db::name('apptvhome_member')->insert(array_merge(array('user_id'=>$userId),$metaData));
            }
            Db::name('apptvhome_registration')->insert(array(
                'user_id'=>$userId,'device_key'=>$deviceKey,'created_at'=>$now,'gift_days'=>$giftDays,
                'register_ip'=>UpdateSecurity::clientIp()
            ));
            $device = Db::name('apptvhome_device')->where('user_id',$userId)->where('device_key',$deviceKey)->find();
            if ($device) Db::name('apptvhome_device')->where('id',intval($device['id']))->update(array('device_name'=>$deviceName,'last_seen'=>$now,'status'=>1));
            else Db::name('apptvhome_device')->insert(array('user_id'=>$userId,'device_key'=>$deviceKey,'device_name'=>$deviceName,'status'=>1,'first_seen'=>$now,'last_seen'=>$now));
            Db::name('apptvhome_registration_reservation')->where('id',intval($reservation['id']))->delete();
            Db::commit();
            return json(array('code'=>1,'msg'=>$giftDays > 0 ? '注册完成，已发放会员奖励。' : '注册完成。','data'=>array('gift_days'=>$giftDays)));
        } catch (\Throwable $e) {
            Db::rollback();
            \think\Log::record('apptvhome registrationComplete: '.$e->getMessage(),'error');
            return json(array('code'=>0,'msg'=>'注册资料处理失败，请重新登录后重试。'));
        }
    }



    /**
     * Public release metadata consumed by the Android app.
     */
    private function releaseChecksum($release, $assetName)
    {
        $url = '';
        foreach ($release['assets'] as $item) if (!empty($item['name']) && $item['name'] === 'SHA256SUMS.txt') $url = isset($item['browser_download_url']) ? $item['browser_download_url'] : '';
        if ($url === '') return '';
        $body = false;
        if (function_exists('curl_init')) {
            $ch = curl_init($url);
            curl_setopt_array($ch,array(CURLOPT_RETURNTRANSFER=>true,CURLOPT_FOLLOWLOCATION=>true,CURLOPT_CONNECTTIMEOUT=>5,CURLOPT_TIMEOUT=>10,CURLOPT_USERAGENT=>'YSMao-AppleTV-Updater'));
            $body = curl_exec($ch); $status = intval(curl_getinfo($ch,CURLINFO_HTTP_CODE)); curl_close($ch);
            if ($status < 200 || $status >= 300) $body = false;
        } else {
            $body = @file_get_contents($url,false,stream_context_create(array('http'=>array('timeout'=>10))));
        }
        if (!is_string($body)) return '';
        $pattern = '/^([a-f0-9]{64})\s+\*?' . preg_quote($assetName,'/') . '\s*$/mi';
        return preg_match($pattern,$body,$match) ? strtolower($match[1]) : '';
    }

    public function appUpdate()
    {
        Schema::ensure();
        $deviceKey = trim((string)$this->request->get('device_key',''));
        $ipHash = UpdateSecurity::ipHash();
        $deviceHash = $deviceKey !== '' ? UpdateSecurity::deviceHash($deviceKey) : '';
        $updatePolicy = UpdateSecurity::policy();
        if (UpdateSecurity::recentCount('check','ip_hash',$ipHash,600) >= max(1,intval($updatePolicy['check_ip_10m']))) {
            UpdateSecurity::logEvent('blocked',$ipHash,$deviceHash,0,'版本检查超过 IP 频率限制');
            return json(array('code'=>0,'msg'=>'检查更新过于频繁，请稍后再试。'));
        }
        if ($deviceHash !== '' && UpdateSecurity::recentCount('check','device_hash',$deviceHash,600) >= 10) {
            UpdateSecurity::logEvent('blocked',$ipHash,$deviceHash,0,'版本检查超过设备频率限制');
            return json(array('code'=>0,'msg'=>'此设备检查更新过于频繁，请稍后再试。'));
        }
        UpdateSecurity::logEvent('check',$ipHash,$deviceHash,0,'APP 检查更新');

        // A withdrawn managed release must not fall through to the public GitHub fallback.
        $managedRecord = Db::name('apptvhome_update_release')->where('id',1)->find();
        if ($managedRecord && intval($managedRecord['status']) !== 1) {
            return json(array('code'=>0,'msg'=>'当前暂无可用的托管更新版本。'));
        }
        // 新版 APP 优先使用后台托管的私有 APK 和短时授权下载。
        $managed = $managedRecord && intval($managedRecord['status']) === 1 ? $managedRecord : false;
        if ($managed && $deviceKey !== '' && !empty($managed['apk_path']) && is_file($managed['apk_path'])) {
            $data = array(
                'version_name'=>(string)$managed['version_name'],
                'version_code'=>intval($managed['version_code']),
                'apk_url'=>'',
                'apk_sha256'=>(string)$managed['apk_sha256'],
                'release_notes'=>(string)$managed['release_notes'],
                'published_at'=>date('c',intval($managed['published_at'])),
                'force_update'=>intval($managed['force_update']) === 1,
                'min_version_code'=>intval($managed['min_version_code']),
                'download_mode'=>'token',
                'download_enabled'=>intval($updatePolicy['enabled']) === 1
            );
            // Legacy clients without a device key retain the previous public Release path.
            if ($deviceKey === '') {
                $data['download_mode'] = 'legacy';
                $data['apk_url'] = '';
            }
            return json(array('code'=>1,'msg'=>'ok','data'=>$data));
        }

        // Backward-compatible fallback until the administrator publishes a managed APK.
        $release = Cache::get('apptvhome_latest_release');
        if (!is_array($release) || empty($release['tag_name']) || empty($release['assets'])) {
            $url = 'https://api.github.com/repos/pcdbys-glitch/AppleTVAndroid/releases/latest';
            $raw = false;
            if (function_exists('curl_init')) {
                $ch = curl_init($url);
                curl_setopt_array($ch, array(CURLOPT_RETURNTRANSFER=>true,CURLOPT_FOLLOWLOCATION=>true,
                    CURLOPT_CONNECTTIMEOUT=>5,CURLOPT_TIMEOUT=>10,
                    CURLOPT_HTTPHEADER=>array('Accept: application/vnd.github+json','User-Agent: YSMao-AppleTV-Updater')));
                $raw = curl_exec($ch);
                $status = intval(curl_getinfo($ch, CURLINFO_HTTP_CODE));
                curl_close($ch);
                if ($status < 200 || $status >= 300) $raw = false;
            } else {
                $context = stream_context_create(array('http'=>array('timeout'=>10,
                    'header'=>"Accept: application/vnd.github+json\r\nUser-Agent: YSMao-AppleTV-Updater\r\n")));
                $raw = @file_get_contents($url, false, $context);
            }
            $release = is_string($raw) ? json_decode($raw, true) : null;
            if (!is_array($release) || empty($release['tag_name']) || empty($release['assets'])) {
                return json(array('code'=>0,'msg'=>'暂时无法获取更新信息，请稍后重试。'));
            }
            Cache::set('apptvhome_latest_release',$release,900);
        }
        $version = ltrim((string)$release['tag_name'], 'vV');
        $parts = explode('.', $version);
        $versionCode = intval(end($parts));
        $assets = array();
        foreach ($release['assets'] as $asset) {
            if (!empty($asset['name']) && !empty($asset['browser_download_url'])) $assets[$asset['name']] = $asset;
        }
        if (empty($assets['AppleTV.apk'])) return json(array('code'=>0,'msg'=>'最新版本尚未发布完整安装包。'));
        $apkDigest = isset($assets['AppleTV.apk']['digest']) ? preg_replace('/^sha256:/i','',(string)$assets['AppleTV.apk']['digest']) : '';
        if ($apkDigest === '') $apkDigest = $this->releaseChecksum($release,'AppleTV.apk');
        return json(array('code'=>1,'msg'=>'ok','data'=>array(
            'version_name'=>$version,'version_code'=>$versionCode,'apk_url'=>$assets['AppleTV.apk']['browser_download_url'],
            'apk_sha256'=>$apkDigest,
            'release_notes'=>isset($release['body']) ? (string)$release['body'] : '',
            'published_at'=>isset($release['published_at']) ? $release['published_at'] : '',
            'release_url'=>isset($release['html_url']) ? $release['html_url'] : '',
            'force_update'=>false,'download_mode'=>'legacy'
        )));
    }

    public function requestUpdateDownload()
    {
        Schema::ensure();
        $deviceKey = trim((string)$this->request->post('device_key',''));
        $installedCode = intval($this->request->post('version_code',0));
        $release = Db::name('apptvhome_update_release')->where('id',1)->where('status',1)->find();
        if (!$release) return json(array('code'=>0,'msg'=>'当前没有已发布的更新。'));
        if (intval($release['version_code']) <= $installedCode) return json(array('code'=>0,'msg'=>'当前版本已经是最新版本。'));
        return json(UpdateSecurity::requestGrant($deviceKey));
    }

    public function downloadApk()
    {
        $token = (string)$this->request->header('x-update-token','');
        $deviceKey = (string)$this->request->header('x-device-key','');
        if ($token === '' && isset($_SERVER['HTTP_X_UPDATE_TOKEN'])) $token = (string)$_SERVER['HTTP_X_UPDATE_TOKEN'];
        if ($deviceKey === '' && isset($_SERVER['HTTP_X_DEVICE_KEY'])) $deviceKey = (string)$_SERVER['HTTP_X_DEVICE_KEY'];
        UpdateSecurity::streamApk($token,$deviceKey);
    }

    public function bindDevice()
    {
        Schema::ensure();
        $check = $this->currentUser();
        if (!is_array($check) || intval($check['code']) !== 1) {
            return $this->authFailure($check,'请先登录。');
        }
        $userId = intval($check['info']['user_id']);
        $deviceKey = trim((string)$this->request->post('device_key',$this->request->header('x-device-key','')));
        $deviceName = substr(trim((string)$this->request->post('device_name','')),0,120);
        if ($deviceKey === '' || strlen($deviceKey) > 128) return json(array('code'=>0,'msg'=>'设备标识无效。'));
        $meta = Db::name('apptvhome_member')->where('user_id',$userId)->find();
        $deviceLimit = $meta && isset($meta['device_limit']) ? max(0,min(100,intval($meta['device_limit']))) : 0;
        Db::startTrans();
        try {
            Db::name('user')->where('user_id',$userId)->lock(true)->find();
            $existing = Db::name('apptvhome_device')->where('user_id',$userId)->where('device_key',$deviceKey)->lock(true)->find();
            $activeCount = intval(Db::name('apptvhome_device')->where('user_id',$userId)->where('status',1)->count());
            if (!$existing && $deviceLimit > 0 && $activeCount >= $deviceLimit) {
                Db::rollback();
                return json(array('code'=>0,'msg'=>'此账号绑定设备数量已达到管理员设置的上限，请先联系管理员处理旧设备。','data'=>array('device_limit'=>$deviceLimit,'bound_devices'=>$activeCount)));
            }
            $now = time();
            if ($existing) {
                Db::name('apptvhome_device')->where('id',intval($existing['id']))->update(array('device_name'=>$deviceName,'last_seen'=>$now,'last_active'=>$now));
            } else {
                Db::name('apptvhome_device')->insert(array('user_id'=>$userId,'device_key'=>$deviceKey,'device_name'=>$deviceName,'status'=>1,'first_seen'=>$now,'last_seen'=>$now,'last_active'=>$now));
            }
            Db::commit();
            return json(array('code'=>1,'msg'=>'设备绑定成功。','data'=>array('device_limit'=>$deviceLimit,'bound_devices'=>$existing ? $activeCount : $activeCount+1,'unlimited'=>$deviceLimit===0?1:0)));
        } catch (\Throwable $e) {
            Db::rollback();
            \think\Log::record('apptvhome bind device: '.$e->getMessage(),'error');
            return json(array('code'=>0,'msg'=>'设备绑定失败，请稍后重试。'));
        }
    }

}
