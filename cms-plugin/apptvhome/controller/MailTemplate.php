<?php
namespace addons\apptvhome\controller;
class MailTemplate
{
    public static function subject($purpose)
    {
        $titles = array('registration'=>'邮箱注册验证','email_bind'=>'账号邮箱验证','bind'=>'账号邮箱验证','password_change'=>'修改密码验证','password_reset'=>'密码重置验证');
        $cfg = get_addon_config('apptvhome');
        $cfg = is_array($cfg) ? $cfg : array();
        $brand = isset($cfg['mail_brand_name']) ? trim((string)$cfg['mail_brand_name']) : 'YSMao';
        if ($brand === '') $brand = 'YSMao';
        return $brand . ' - ' . (isset($titles[$purpose]) ? $titles[$purpose] : $titles['registration']);
    }

    public static function body($purpose)
    {
        $intros = array(
            'registration'=>'欢迎使用 YSMao，请使用以下验证码完成邮箱注册。',
            'email_bind'=>'您正在进行账号邮箱验证，请使用以下验证码完成操作。',
            'bind'=>'您正在进行账号邮箱验证，请使用以下验证码完成操作。',
            'password_change'=>'您正在修改账号密码，请使用以下验证码完成操作。',
            'password_reset'=>'您正在申请重置账号密码，请使用以下验证码继续操作。'
        );
        $intro = isset($intros[$purpose]) ? $intros[$purpose] : $intros['registration'];
        $cfg = get_addon_config('apptvhome');
        $cfg = is_array($cfg) ? $cfg : array();
        $brand = isset($cfg['mail_brand_name']) ? trim((string)$cfg['mail_brand_name']) : 'YSMao';
        $headerTitle = isset($cfg['mail_header_title']) ? trim((string)$cfg['mail_header_title']) : 'ACCOUNT SECURITY';
        if ($brand === '') $brand = 'YSMao';
        if ($headerTitle === '') $headerTitle = 'ACCOUNT SECURITY';
        $brand = htmlspecialchars($brand, ENT_QUOTES, 'UTF-8');
        $headerTitle = htmlspecialchars($headerTitle, ENT_QUOTES, 'UTF-8');
        return '<!doctype html><html><body style="margin:0;padding:0;background:#f3f5f8;font-family:Arial,Helvetica,sans-serif;color:#202633;">'
            . '<table role="presentation" width="100%" cellspacing="0" cellpadding="0" border="0" style="background:#f3f5f8;padding:32px 12px;"><tr><td align="center">'
            . '<table role="presentation" width="100%" cellspacing="0" cellpadding="0" border="0" style="max-width:560px;background:#ffffff;border:1px solid #e8ebf0;border-radius:12px;overflow:hidden;">'
            . '<tr><td style="padding:28px 32px 18px;border-bottom:1px solid #edf0f4;"><div style="font-size:20px;font-weight:700;color:#202633;">' . $brand . '</div><div style="margin-top:6px;font-size:12px;color:#8992a1;letter-spacing:1px;">' . $headerTitle . '</div></td></tr>'
            . '<tr><td style="padding:28px 32px 8px;font-size:16px;line-height:1.7;color:#303846;">' . $intro . '</td></tr>'
            . '<tr><td style="padding:12px 32px 8px;"><div style="padding:18px 12px;background:#f6f8fb;border:1px solid #edf0f4;border-radius:8px;text-align:center;font-size:32px;line-height:1.3;font-weight:700;letter-spacing:8px;color:#202633;">{$code}</div></td></tr>'
            . '<tr><td style="padding:10px 32px 4px;font-size:13px;line-height:1.8;color:#697386;">验证码有效期为 <strong style="color:#303846;">{$time} 分钟</strong>，请及时完成验证。</td></tr>'
            . '<tr><td style="padding:14px 32px 28px;font-size:12px;line-height:1.8;color:#929baa;">如果这不是您本人的操作，请忽略此邮件。请勿向任何人透露验证码。</td></tr>'
            . '<tr><td style="padding:16px 32px;background:#fafbfc;border-top:1px solid #edf0f4;font-size:11px;line-height:1.7;color:#a0a8b5;">此邮件由系统自动发送，请勿直接回复。<br>© ' . $brand . '</td></tr>'
            . '</table></td></tr></table></body></html>';
    }
    /** Legacy helper retained for compatibility with older plugin call sites. */
    public static function normalize($body)
    {
        $body = trim((string)$body);
        if ($body === '') return $body;
        if (preg_match('/<(?:!doctype|html|body|table|div|p|br|h[1-6]|section|span)\\b/i', $body)) return $body;
        $safe = htmlspecialchars($body, ENT_QUOTES, 'UTF-8');
        $safe = preg_replace('/\\{\\$code\\}/', '<span style="display:inline-block;margin:8px 0;padding:12px 24px;background:#eef3fb;border-radius:9px;color:#245fb5;font-size:26px;font-weight:700;letter-spacing:5px;">{$code}</span>', $safe);
        $safe = nl2br($safe, false);
        return '<!doctype html><html><body style="margin:0;padding:32px 12px;background:#f4f6fa;font-family:Arial,Helvetica,sans-serif;color:#26364d;">'
            . '<table role="presentation" width="100%" cellspacing="0" cellpadding="0" style="border-collapse:collapse;"><tr><td align="center">'
            . '<table role="presentation" width="100%" cellspacing="0" cellpadding="0" style="max-width:560px;background:#ffffff;border:1px solid #e7edf5;border-radius:14px;border-collapse:separate;overflow:hidden;">'
            . '<tr><td style="padding:26px 30px;font-size:15px;line-height:1.9;">' . $safe . '</td></tr>'
            . '</table></td></tr></table></body></html>';
    }

}
