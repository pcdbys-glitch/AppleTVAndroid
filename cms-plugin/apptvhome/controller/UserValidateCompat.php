<?php
namespace app\validate;

use think\Validate;

/**
 * Compatibility validator for AppleCMS installations where the validator
 * requested by ThinkPHP Loader (app\\validate\\User) is missing.
 * Rules match the upstream AppleCMS V10 User validator.
 */
if (!class_exists(__NAMESPACE__ . '\\User', false)) {
    class User extends Validate
    {
        protected $rule = array(
            'user_name' => 'require|min:6|max:16',
            'user_pwd'  => 'require',
        );

        protected $message = array(
            'user_name.require' => 'validate/require_name',
            'user_name.min'     => 'validate/require_name_min',
            'user_name.max'     => '账号长度不能超过16位',
            'user_pwd.require'  => 'validate/require_pass',
        );

        protected $scene = array(
            'add'  => array('user_name', 'user_pwd'),
            'edit' => array('user_name'),
        );
    }
}
