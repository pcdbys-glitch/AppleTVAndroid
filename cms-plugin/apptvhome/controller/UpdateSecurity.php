<?php
namespace addons\apptvhome\controller;

use think\Db;

class UpdateSecurity
{
    public static function policy()
    {
        $row = Db::name('apptvhome_update_policy')->where('id',1)->find();
        return array_merge(array(
            'enabled'=>1, 'check_ip_10m'=>10, 'grant_ip_1m'=>5, 'grant_device_10m'=>3,
            'ip_daily_bytes'=>524288000, 'device_daily_bytes'=>1073741824,
            'global_daily_bytes'=>21474836480, 'max_ip_concurrent'=>2,
            'max_global_concurrent'=>3, 'token_ttl'=>1800
        ), is_array($row) ? $row : array());
    }

    private static function ipInCidr($ip, $cidr)
    {
        $parts = explode('/', $cidr, 2);
        $address = @inet_pton($ip);
        $network = @inet_pton($parts[0]);
        if ($address === false || $network === false || strlen($address) !== strlen($network)) return false;
        $bits = isset($parts[1]) ? intval($parts[1]) : strlen($address) * 8;
        if ($bits < 0 || $bits > strlen($address) * 8) return false;
        for ($i=0; $i<strlen($address); $i++) {
            $remaining = $bits - $i * 8;
            if ($remaining <= 0) break;
            $mask = $remaining >= 8 ? 255 : ((255 << (8 - $remaining)) & 255);
            if ((ord($address[$i]) & $mask) !== (ord($network[$i]) & $mask)) return false;
        }
        return true;
    }

    public static function clientIp()
    {
        // Only trust CF-Connecting-IP when the TCP peer is in Cloudflare's published edge ranges.
        $remote = isset($_SERVER['REMOTE_ADDR']) ? trim((string)$_SERVER['REMOTE_ADDR']) : '';
        $cfClient = isset($_SERVER['HTTP_CF_CONNECTING_IP']) ? trim((string)$_SERVER['HTTP_CF_CONNECTING_IP']) : '';
        $cloudflareRanges = array(
            '173.245.48.0/20','103.21.244.0/22','103.22.200.0/22','103.31.4.0/22',
            '141.101.64.0/18','108.162.192.0/18','190.93.240.0/20','188.114.96.0/20',
            '197.234.240.0/22','198.41.128.0/17','162.158.0.0/15','104.16.0.0/13',
            '104.24.0.0/14','172.64.0.0/13','131.0.72.0/22',
            '2400:cb00::/32','2606:4700::/32','2803:f800::/32','2405:b500::/32',
            '2405:8100::/32','2a06:98c0::/29','2c0f:f248::/32'
        );
        if (filter_var($cfClient,FILTER_VALIDATE_IP)) {
            foreach ($cloudflareRanges as $range) {
                if (self::ipInCidr($remote,$range)) return $cfClient;
            }
        }
        // Do not fall back to arbitrary X-Forwarded-For / X-Real-IP values:
        // they are client-controlled unless a trusted proxy is explicitly verified.
        return filter_var($remote,FILTER_VALIDATE_IP) ? $remote : 'unknown';
    }

    public static function ipHash()
    {
        return hash('sha256', self::clientIp());
    }

    public static function deviceHash($deviceKey)
    {
        return hash('sha256', trim((string)$deviceKey));
    }

    public static function logEvent($event, $ipHash, $deviceHash, $bytes, $detail)
    {
        try {
            Db::name('apptvhome_update_log')->insert(array(
                'event'=>substr((string)$event,0,32), 'ip_hash'=>$ipHash,
                'device_hash'=>$deviceHash, 'bytes'=>max(0,intval($bytes)),
                'detail'=>substr((string)$detail,0,255), 'created_at'=>time()
            ));
        } catch (\Exception $e) { }
    }

    public static function recentCount($event, $field, $hash, $seconds)
    {
        if (!in_array($field, array('ip_hash','device_hash'), true)) return 0;
        return intval(Db::name('apptvhome_update_log')
            ->where('event',$event)->where($field,$hash)
            ->where('created_at','>',time()-intval($seconds))->count());
    }

    public static function ensureUsageRow($day, $scopeType, $scopeKey)
    {
        try {
            Db::name('apptvhome_update_usage')->insert(array(
                'usage_day'=>$day, 'scope_type'=>$scopeType, 'scope_key'=>$scopeKey,
                'bytes_reserved'=>0, 'request_count'=>0, 'updated_at'=>time()
            ));
        } catch (\Exception $e) { }
    }

    public static function requestGrant($deviceKey)
    {
        Schema::ensure();
        $deviceKey = trim((string)$deviceKey);
        if (strlen($deviceKey) < 16 || strlen($deviceKey) > 128) {
            return array('code'=>0,'msg'=>'设备标识无效，请重启 APP 后重试。');
        }
        $policy = self::policy();
        if (intval($policy['enabled']) !== 1) return array('code'=>0,'msg'=>'管理员暂时关闭了 APP 更新下载。');

        $ipHash = self::ipHash();
        $deviceHash = self::deviceHash($deviceKey);
        if (self::recentCount('grant','ip_hash',$ipHash,60) >= max(1,intval($policy['grant_ip_1m']))) {
            self::logEvent('blocked',$ipHash,$deviceHash,0,'下载授权请求超过 IP 频率限制');
            return array('code'=>0,'msg'=>'请求过于频繁，请稍后再试。');
        }
        if (self::recentCount('grant','device_hash',$deviceHash,600) >= max(1,intval($policy['grant_device_10m']))) {
            self::logEvent('blocked',$ipHash,$deviceHash,0,'下载授权请求超过设备频率限制');
            return array('code'=>0,'msg'=>'此设备获取下载授权过于频繁，请稍后再试。');
        }

        $release = Db::name('apptvhome_update_release')->where('id',1)->where('status',1)->find();
        if (!$release || empty($release['apk_path']) || !is_file($release['apk_path'])) {
            return array('code'=>0,'msg'=>'当前没有可用的更新安装包。');
        }
        $size = intval($release['apk_size']);
        if ($size < 1024 || $size > 200 * 1024 * 1024 || intval(@filesize($release['apk_path'])) !== $size) {
            return array('code'=>0,'msg'=>'更新安装包状态异常，请联系管理员。');
        }

        $now = time();
        $activeIp = intval(Db::name('apptvhome_update_token')->where('ip_hash',$ipHash)->where('status',1)->where('active_until','>',$now)->count());
        $activeAll = intval(Db::name('apptvhome_update_token')->where('status',1)->where('active_until','>',$now)->count());
        if ($activeIp >= max(1,intval($policy['max_ip_concurrent'])) ||
            $activeAll >= max(1,intval($policy['max_global_concurrent']))) {
            self::logEvent('blocked',$ipHash,$deviceHash,0,'更新下载并发数达到上限');
            return array('code'=>0,'msg'=>'当前下载人数较多，请稍后再试。');
        }

        $day = date('Y-m-d');
        self::ensureUsageRow($day,'global',hash('sha256','global'));
        self::ensureUsageRow($day,'ip',$ipHash);
        self::ensureUsageRow($day,'device',$deviceHash);
        $globalUsage = Db::name('apptvhome_update_usage')->where(array('usage_day'=>$day,'scope_type'=>'global','scope_key'=>hash('sha256','global')))->find();
        $ipUsage = Db::name('apptvhome_update_usage')->where(array('usage_day'=>$day,'scope_type'=>'ip','scope_key'=>$ipHash))->find();
        $deviceUsage = Db::name('apptvhome_update_usage')->where(array('usage_day'=>$day,'scope_type'=>'device','scope_key'=>$deviceHash))->find();
        if (intval($globalUsage['bytes_reserved']) >= intval($policy['global_daily_bytes']) ||
            intval($ipUsage['bytes_reserved']) >= intval($policy['ip_daily_bytes']) ||
            intval($deviceUsage['bytes_reserved']) >= intval($policy['device_daily_bytes'])) {
            self::logEvent('blocked',$ipHash,$deviceHash,0,'每日下载流量配额已用尽');
            return array('code'=>0,'msg'=>'今日更新下载流量已达到限制，请稍后再试。');
        }

        try { $token = bin2hex(random_bytes(32)); }
        catch (\Exception $e) { return array('code'=>0,'msg'=>'无法生成安全下载凭证，请稍后重试。'); }
        $ttl = max(300,min(3600,intval($policy['token_ttl'])));
        Db::name('apptvhome_update_token')->insert(array(
            'token_hash'=>hash('sha256',$token), 'release_id'=>1, 'device_hash'=>$deviceHash,
            'ip_hash'=>$ipHash, 'expires_at'=>$now+$ttl, 'active_until'=>0,
            'request_count'=>0, 'bytes_reserved'=>0, 'active_requests'=>0,
            'status'=>1, 'created_at'=>$now, 'last_seen'=>$now
        ));
        self::logEvent('grant',$ipHash,$deviceHash,0,'已签发短时下载凭证');
        return array('code'=>1,'msg'=>'ok','data'=>array(
            'download_path'=>'index.php/addons/apptvhome/api/downloadApk',
            'token'=>$token,'expires_at'=>$now+$ttl,'file_size'=>$size,
            'version_name'=>(string)$release['version_name']
        ));
    }

    public static function streamApk($token, $deviceKey)
    {
        Schema::ensure();
        if (!isset($_SERVER['REQUEST_METHOD']) || strtoupper($_SERVER['REQUEST_METHOD']) !== 'GET') self::deny(405,'仅允许 GET 下载请求。');
        $token = trim((string)$token);
        $deviceHash = self::deviceHash($deviceKey);
        $ipHash = self::ipHash();
        if (self::recentCount('download_denied','ip_hash',$ipHash,60) >= 30) self::deny(429,'下载请求过于频繁，请稍后再试。');
        if (!preg_match('/^[a-f0-9]{64}$/i',$token) || strlen((string)$deviceKey) < 16) {
            self::logEvent('download_denied',$ipHash,$deviceHash,0,'缺少有效下载令牌或设备标识');
            self::deny(403,'下载授权无效。');
        }
        $row = Db::name('apptvhome_update_token')->where('token_hash',hash('sha256',$token))->where('device_hash',$deviceHash)->where('status',1)->find();
        $now = time();
        if (!$row || intval($row['expires_at']) < $now) {
            self::logEvent('download_denied',$ipHash,$deviceHash,0,'令牌不存在、设备不匹配或已过期');
            self::deny(403,'下载授权已过期，请重新检查更新。');
        }
        if (empty($row['ip_hash']) || !hash_equals((string)$row['ip_hash'], (string)$ipHash)) {
            self::logEvent('download_denied',$ipHash,$deviceHash,0,'下载令牌 IP 与授权 IP 不匹配');
            self::deny(403,'下载网络环境已变化，请重新检查更新并获取下载授权。');
        }
        $policy = self::policy();
        if (intval($policy['enabled']) !== 1) self::deny(403,'管理员已暂停更新下载。');

        $release = Db::name('apptvhome_update_release')->where('id',intval($row['release_id']))->where('status',1)->find();
        if (!$release || !is_file($release['apk_path'])) self::deny(404,'更新安装包不存在。');
        $path = realpath($release['apk_path']);
        $size = intval($release['apk_size']);
        if (!$path || $size < 1024 || $size > 200 * 1024 * 1024 || intval(@filesize($path)) !== $size) self::deny(404,'更新安装包不可用。');

        $start = 0; $end = $size - 1; $partial = false;
        $range = isset($_SERVER['HTTP_RANGE']) ? trim((string)$_SERVER['HTTP_RANGE']) : '';
        if ($range !== '') {
            if (!preg_match('/^bytes=(\d*)-(\d*)$/',$range,$m)) self::deny(416,'不支持此下载分段。');
            if ($m[1] === '' && $m[2] === '') self::deny(416,'下载分段无效。');
            if ($m[1] === '') {
                $suffix = intval($m[2]);
                if ($suffix < 1) self::deny(416,'下载分段无效。');
                $start = max(0,$size-$suffix);
            } else {
                $start = intval($m[1]);
                if ($m[2] !== '') $end = intval($m[2]);
            }
            if ($start >= $size || $end < $start) self::deny(416,'下载分段超出文件范围。');
            $end = min($end,$size-1);
            $partial = true;
        }
        $length = $end - $start + 1;
        $day = date('Y-m-d');
        $globalKey = hash('sha256','global');
        self::ensureUsageRow($day,'global',$globalKey);
        self::ensureUsageRow($day,'ip',$ipHash);
        self::ensureUsageRow($day,'device',$deviceHash);

        Db::startTrans();
        try {
            $lockedToken = Db::name('apptvhome_update_token')->where('id',intval($row['id']))->lock(true)->find();
            if (!$lockedToken || intval($lockedToken['status']) !== 1 ||
                intval($lockedToken['expires_at']) < $now ||
                intval($lockedToken['request_count']) >= 32 ||
                intval($lockedToken['bytes_reserved']) + $length > $size * 2 ||
                (intval($lockedToken['active_requests']) > 0 && intval($lockedToken['active_until']) > $now)) {
                Db::rollback();
                self::logEvent('blocked',$ipHash,$deviceHash,0,'令牌下载次数、字节或单会话并发限制触发');
                self::deny(429,'下载请求次数或并发限制已达到，请重新获取下载授权。');
            }
            $global = Db::name('apptvhome_update_usage')->where(array('usage_day'=>$day,'scope_type'=>'global','scope_key'=>$globalKey))->lock(true)->find();
            $ip = Db::name('apptvhome_update_usage')->where(array('usage_day'=>$day,'scope_type'=>'ip','scope_key'=>$ipHash))->lock(true)->find();
            $device = Db::name('apptvhome_update_usage')->where(array('usage_day'=>$day,'scope_type'=>'device','scope_key'=>$deviceHash))->lock(true)->find();
            if (!$global || !$ip || !$device ||
                intval($global['bytes_reserved']) + $length > intval($policy['global_daily_bytes']) ||
                intval($ip['bytes_reserved']) + $length > intval($policy['ip_daily_bytes']) ||
                intval($device['bytes_reserved']) + $length > intval($policy['device_daily_bytes'])) {
                Db::rollback();
                self::logEvent('blocked',$ipHash,$deviceHash,0,'下载过程中达到每日流量上限');
                self::deny(429,'今日更新下载流量已达到限制。');
            }
            // The locked global/IP quota rows serialize admission checks for concurrent streams.
            $activeIp = intval(Db::name('apptvhome_update_token')->where('ip_hash',$ipHash)->where('status',1)->where('active_until','>',$now)->count());
            $activeAll = intval(Db::name('apptvhome_update_token')->where('status',1)->where('active_until','>',$now)->count());
            if ($activeIp >= max(1,intval($policy['max_ip_concurrent'])) ||
                $activeAll >= max(1,intval($policy['max_global_concurrent']))) {
                Db::rollback();
                self::logEvent('blocked',$ipHash,$deviceHash,0,'IP 或全站并发下载限制触发');
                self::deny(429,'当前下载并发数已达到限制。');
            }
            Db::name('apptvhome_update_token')->where('id',intval($row['id']))->update(array(
                'request_count'=>intval($lockedToken['request_count'])+1,
                'bytes_reserved'=>intval($lockedToken['bytes_reserved'])+$length,
                'active_requests'=>1,'active_until'=>$now+120,'last_seen'=>$now
            ));
            foreach (array($global,$ip,$device) as $usage) {
                Db::name('apptvhome_update_usage')->where(array(
                    'usage_day'=>$day,'scope_type'=>$usage['scope_type'],'scope_key'=>$usage['scope_key']
                ))->update(array(
                    'bytes_reserved'=>intval($usage['bytes_reserved'])+$length,
                    'request_count'=>intval($usage['request_count'])+1,'updated_at'=>$now
                ));
            }
            Db::commit();
        } catch (\Exception $e) {
            Db::rollback();
            self::deny(503,'下载服务暂时繁忙，请稍后重试。');
        }

        while (ob_get_level() > 0) @ob_end_clean();
        @set_time_limit(0);
        ignore_user_abort(true);
        @ini_set('zlib.output_compression','Off');
        header('Content-Type: application/vnd.android.package-archive');
        header('Content-Disposition: attachment; filename="YSMao-'.preg_replace('/[^a-zA-Z0-9._-]/','',(string)$release['version_name']).'.apk"');
        header('Accept-Ranges: bytes');
        header('Content-Length: '.$length);
        header('Cache-Control: private, no-store, no-cache, must-revalidate');
        header('X-Content-Type-Options: nosniff');
        if ($partial) {
            http_response_code(206);
            header('Content-Range: bytes '.$start.'-'.$end.'/'.$size);
        }
        $handle = @fopen($path,'rb');
        if (!$handle || fseek($handle,$start)!==0) {
            if ($handle) fclose($handle);
            self::finishReservation($row['id'],$day,$globalKey,$ipHash,$deviceHash,$length,0);
            self::deny(500,'无法读取更新安装包。');
        }
        $sent = 0;
        $lastHeartbeatBytes = 0;
        $lastHeartbeatAt = time();
        while ($sent < $length && !connection_aborted()) {
            $chunk = fread($handle,min(65536,$length-$sent));
            if ($chunk === false || $chunk === '') break;
            echo $chunk;
            $sent += strlen($chunk);
            @flush();
            if ($sent - $lastHeartbeatBytes >= 4 * 1024 * 1024 || time() - $lastHeartbeatAt >= 15) {
                Db::name('apptvhome_update_token')->where('id',intval($row['id']))->update(array('active_until'=>time()+120,'expires_at'=>time()+max(300,intval($policy['token_ttl'])),'last_seen'=>time()));
                $lastHeartbeatBytes = $sent;
                $lastHeartbeatAt = time();
            }
        }
        fclose($handle);
        self::finishReservation($row['id'],$day,$globalKey,$ipHash,$deviceHash,$length,$sent);
        self::logEvent('download',$ipHash,$deviceHash,$sent,'APK 分段下载完成');
        exit;
    }

    private static function finishReservation($tokenId,$day,$globalKey,$ipHash,$deviceHash,$reserved,$sent)
    {
        $refund = max(0,intval($reserved)-intval($sent));
        Db::startTrans();
        try {
            if ($refund > 0) {
                foreach (array(
                    array('global',$globalKey),array('ip',$ipHash),array('device',$deviceHash)
                ) as $scope) {
                    Db::name('apptvhome_update_usage')->where(array(
                        'usage_day'=>$day,'scope_type'=>$scope[0],'scope_key'=>$scope[1]
                    ))->setDec('bytes_reserved',$refund);
                }
                Db::name('apptvhome_update_token')->where('id',intval($tokenId))->setDec('bytes_reserved',$refund);
            }
            Db::name('apptvhome_update_token')->where('id',intval($tokenId))->update(array('active_requests'=>0,'active_until'=>0,'last_seen'=>time()));
            Db::commit();
        } catch (\Exception $e) { Db::rollback(); }
    }

    private static function deny($status,$message)
    {
        while (ob_get_level() > 0) @ob_end_clean();
        http_response_code(intval($status));
        header('Content-Type: application/json; charset=utf-8');
        header('Cache-Control: no-store');
        echo json_encode(array('code'=>0,'msg'=>$message),JSON_UNESCAPED_UNICODE);
        exit;
    }
}
