<?php
namespace app\model;

/**
 * Compatibility bridge for AppleCMS plugin requests where model('msg')
 * resolves to app\model\Msg while the installed native model lives at
 * app\common\model\Msg.
 */
if (!class_exists(__NAMESPACE__ . '\\Msg', false)) {
    class Msg extends \\app\\common\\model\\Msg
    {
    }
}
