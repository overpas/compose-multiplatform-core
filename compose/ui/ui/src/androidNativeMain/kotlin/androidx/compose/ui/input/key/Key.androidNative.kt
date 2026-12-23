/*
 * Copyright 2020 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package androidx.compose.ui.input.key

import platform.android.*

/** Android Native key values use the NDK key code delivered by AKeyEvent_getKeyCode. */
actual value class Key(val keyCode: Long) {
    actual companion object {
        actual val Unknown: Key
            get() = Key(AKEYCODE_UNKNOWN.toLong())

        actual val SoftLeft: Key
            get() = Key(AKEYCODE_SOFT_LEFT.toLong())

        actual val SoftRight: Key
            get() = Key(AKEYCODE_SOFT_RIGHT.toLong())

        @Deprecated("Use MoveHome or SystemHome", level = DeprecationLevel.ERROR)
        actual val Home: Key
            get() = Key(AKEYCODE_HOME.toLong())

        actual val SystemHome: Key
            get() = Key(AKEYCODE_HOME.toLong())

        actual val Back: Key
            get() = Key(AKEYCODE_BACK.toLong())

        actual val Help: Key
            get() = Key(AKEYCODE_HELP.toLong())

        actual val NavigatePrevious: Key
            get() = Key(AKEYCODE_NAVIGATE_PREVIOUS.toLong())

        actual val NavigateNext: Key
            get() = Key(AKEYCODE_NAVIGATE_NEXT.toLong())

        actual val NavigateIn: Key
            get() = Key(AKEYCODE_NAVIGATE_IN.toLong())

        actual val NavigateOut: Key
            get() = Key(AKEYCODE_NAVIGATE_OUT.toLong())

        actual val SystemNavigationUp: Key
            get() = Key(AKEYCODE_SYSTEM_NAVIGATION_UP.toLong())

        actual val SystemNavigationDown: Key
            get() = Key(AKEYCODE_SYSTEM_NAVIGATION_DOWN.toLong())

        actual val SystemNavigationLeft: Key
            get() = Key(AKEYCODE_SYSTEM_NAVIGATION_LEFT.toLong())

        actual val SystemNavigationRight: Key
            get() = Key(AKEYCODE_SYSTEM_NAVIGATION_RIGHT.toLong())

        actual val Call: Key
            get() = Key(AKEYCODE_CALL.toLong())

        actual val EndCall: Key
            get() = Key(AKEYCODE_ENDCALL.toLong())

        actual val DirectionUp: Key
            get() = Key(AKEYCODE_DPAD_UP.toLong())

        actual val DirectionDown: Key
            get() = Key(AKEYCODE_DPAD_DOWN.toLong())

        actual val DirectionLeft: Key
            get() = Key(AKEYCODE_DPAD_LEFT.toLong())

        actual val DirectionRight: Key
            get() = Key(AKEYCODE_DPAD_RIGHT.toLong())

        actual val DirectionCenter: Key
            get() = Key(AKEYCODE_DPAD_CENTER.toLong())

        actual val DirectionUpLeft: Key
            get() = Key(AKEYCODE_DPAD_UP_LEFT.toLong())

        actual val DirectionDownLeft: Key
            get() = Key(AKEYCODE_DPAD_DOWN_LEFT.toLong())

        actual val DirectionUpRight: Key
            get() = Key(AKEYCODE_DPAD_UP_RIGHT.toLong())

        actual val DirectionDownRight: Key
            get() = Key(AKEYCODE_DPAD_DOWN_RIGHT.toLong())

        actual val VolumeUp: Key
            get() = Key(AKEYCODE_VOLUME_UP.toLong())

        actual val VolumeDown: Key
            get() = Key(AKEYCODE_VOLUME_DOWN.toLong())

        actual val Power: Key
            get() = Key(AKEYCODE_POWER.toLong())

        actual val Camera: Key
            get() = Key(AKEYCODE_CAMERA.toLong())

        actual val Clear: Key
            get() = Key(AKEYCODE_CLEAR.toLong())

        actual val Zero: Key
            get() = Key(AKEYCODE_0.toLong())

        actual val One: Key
            get() = Key(AKEYCODE_1.toLong())

        actual val Two: Key
            get() = Key(AKEYCODE_2.toLong())

        actual val Three: Key
            get() = Key(AKEYCODE_3.toLong())

        actual val Four: Key
            get() = Key(AKEYCODE_4.toLong())

        actual val Five: Key
            get() = Key(AKEYCODE_5.toLong())

        actual val Six: Key
            get() = Key(AKEYCODE_6.toLong())

        actual val Seven: Key
            get() = Key(AKEYCODE_7.toLong())

        actual val Eight: Key
            get() = Key(AKEYCODE_8.toLong())

        actual val Nine: Key
            get() = Key(AKEYCODE_9.toLong())

        actual val Plus: Key
            get() = Key(AKEYCODE_PLUS.toLong())

        actual val Minus: Key
            get() = Key(AKEYCODE_MINUS.toLong())

        actual val Multiply: Key
            get() = Key(AKEYCODE_STAR.toLong())

        actual val Equals: Key
            get() = Key(AKEYCODE_EQUALS.toLong())

        actual val Pound: Key
            get() = Key(AKEYCODE_POUND.toLong())

        actual val A: Key
            get() = Key(AKEYCODE_A.toLong())

        actual val B: Key
            get() = Key(AKEYCODE_B.toLong())

        actual val C: Key
            get() = Key(AKEYCODE_C.toLong())

        actual val D: Key
            get() = Key(AKEYCODE_D.toLong())

        actual val E: Key
            get() = Key(AKEYCODE_E.toLong())

        actual val F: Key
            get() = Key(AKEYCODE_F.toLong())

        actual val G: Key
            get() = Key(AKEYCODE_G.toLong())

        actual val H: Key
            get() = Key(AKEYCODE_H.toLong())

        actual val I: Key
            get() = Key(AKEYCODE_I.toLong())

        actual val J: Key
            get() = Key(AKEYCODE_J.toLong())

        actual val K: Key
            get() = Key(AKEYCODE_K.toLong())

        actual val L: Key
            get() = Key(AKEYCODE_L.toLong())

        actual val M: Key
            get() = Key(AKEYCODE_M.toLong())

        actual val N: Key
            get() = Key(AKEYCODE_N.toLong())

        actual val O: Key
            get() = Key(AKEYCODE_O.toLong())

        actual val P: Key
            get() = Key(AKEYCODE_P.toLong())

        actual val Q: Key
            get() = Key(AKEYCODE_Q.toLong())

        actual val R: Key
            get() = Key(AKEYCODE_R.toLong())

        actual val S: Key
            get() = Key(AKEYCODE_S.toLong())

        actual val T: Key
            get() = Key(AKEYCODE_T.toLong())

        actual val U: Key
            get() = Key(AKEYCODE_U.toLong())

        actual val V: Key
            get() = Key(AKEYCODE_V.toLong())

        actual val W: Key
            get() = Key(AKEYCODE_W.toLong())

        actual val X: Key
            get() = Key(AKEYCODE_X.toLong())

        actual val Y: Key
            get() = Key(AKEYCODE_Y.toLong())

        actual val Z: Key
            get() = Key(AKEYCODE_Z.toLong())

        actual val Comma: Key
            get() = Key(AKEYCODE_COMMA.toLong())

        actual val Period: Key
            get() = Key(AKEYCODE_PERIOD.toLong())

        actual val AltLeft: Key
            get() = Key(AKEYCODE_ALT_LEFT.toLong())

        actual val AltRight: Key
            get() = Key(AKEYCODE_ALT_RIGHT.toLong())

        actual val ShiftLeft: Key
            get() = Key(AKEYCODE_SHIFT_LEFT.toLong())

        actual val ShiftRight: Key
            get() = Key(AKEYCODE_SHIFT_RIGHT.toLong())

        actual val Tab: Key
            get() = Key(AKEYCODE_TAB.toLong())

        actual val Spacebar: Key
            get() = Key(AKEYCODE_SPACE.toLong())

        actual val Symbol: Key
            get() = Key(AKEYCODE_SYM.toLong())

        actual val Browser: Key
            get() = Key(AKEYCODE_EXPLORER.toLong())

        actual val Envelope: Key
            get() = Key(AKEYCODE_ENVELOPE.toLong())

        actual val Enter: Key
            get() = Key(AKEYCODE_ENTER.toLong())

        actual val Backspace: Key
            get() = Key(AKEYCODE_DEL.toLong())

        actual val Delete: Key
            get() = Key(AKEYCODE_FORWARD_DEL.toLong())

        actual val Escape: Key
            get() = Key(AKEYCODE_ESCAPE.toLong())

        actual val CtrlLeft: Key
            get() = Key(AKEYCODE_CTRL_LEFT.toLong())

        actual val CtrlRight: Key
            get() = Key(AKEYCODE_CTRL_RIGHT.toLong())

        actual val CapsLock: Key
            get() = Key(AKEYCODE_CAPS_LOCK.toLong())

        actual val ScrollLock: Key
            get() = Key(AKEYCODE_SCROLL_LOCK.toLong())

        actual val MetaLeft: Key
            get() = Key(AKEYCODE_META_LEFT.toLong())

        actual val MetaRight: Key
            get() = Key(AKEYCODE_META_RIGHT.toLong())

        actual val Function: Key
            get() = Key(AKEYCODE_FUNCTION.toLong())

        actual val PrintScreen: Key
            get() = Key(AKEYCODE_SYSRQ.toLong())

        actual val Break: Key
            get() = Key(AKEYCODE_BREAK.toLong())

        actual val MoveHome: Key
            get() = Key(AKEYCODE_MOVE_HOME.toLong())

        actual val MoveEnd: Key
            get() = Key(AKEYCODE_MOVE_END.toLong())

        actual val Insert: Key
            get() = Key(AKEYCODE_INSERT.toLong())

        actual val Cut: Key
            get() = Key(AKEYCODE_CUT.toLong())

        actual val Copy: Key
            get() = Key(AKEYCODE_COPY.toLong())

        actual val Paste: Key
            get() = Key(AKEYCODE_PASTE.toLong())

        actual val Grave: Key
            get() = Key(AKEYCODE_GRAVE.toLong())

        actual val LeftBracket: Key
            get() = Key(AKEYCODE_LEFT_BRACKET.toLong())

        actual val RightBracket: Key
            get() = Key(AKEYCODE_RIGHT_BRACKET.toLong())

        actual val Slash: Key
            get() = Key(AKEYCODE_SLASH.toLong())

        actual val Backslash: Key
            get() = Key(AKEYCODE_BACKSLASH.toLong())

        actual val Semicolon: Key
            get() = Key(AKEYCODE_SEMICOLON.toLong())

        actual val Apostrophe: Key
            get() = Key(AKEYCODE_APOSTROPHE.toLong())

        actual val At: Key
            get() = Key(AKEYCODE_AT.toLong())

        actual val Number: Key
            get() = Key(AKEYCODE_NUM.toLong())

        actual val HeadsetHook: Key
            get() = Key(AKEYCODE_HEADSETHOOK.toLong())

        actual val Focus: Key
            get() = Key(AKEYCODE_FOCUS.toLong())

        actual val Menu: Key
            get() = Key(AKEYCODE_MENU.toLong())

        actual val Notification: Key
            get() = Key(AKEYCODE_NOTIFICATION.toLong())

        actual val Search: Key
            get() = Key(AKEYCODE_SEARCH.toLong())

        actual val PageUp: Key
            get() = Key(AKEYCODE_PAGE_UP.toLong())

        actual val PageDown: Key
            get() = Key(AKEYCODE_PAGE_DOWN.toLong())

        actual val PictureSymbols: Key
            get() = Key(AKEYCODE_PICTSYMBOLS.toLong())

        actual val SwitchCharset: Key
            get() = Key(AKEYCODE_SWITCH_CHARSET.toLong())

        actual val ButtonA: Key
            get() = Key(AKEYCODE_BUTTON_A.toLong())

        actual val ButtonB: Key
            get() = Key(AKEYCODE_BUTTON_B.toLong())

        actual val ButtonC: Key
            get() = Key(AKEYCODE_BUTTON_C.toLong())

        actual val ButtonX: Key
            get() = Key(AKEYCODE_BUTTON_X.toLong())

        actual val ButtonY: Key
            get() = Key(AKEYCODE_BUTTON_Y.toLong())

        actual val ButtonZ: Key
            get() = Key(AKEYCODE_BUTTON_Z.toLong())

        actual val ButtonL1: Key
            get() = Key(AKEYCODE_BUTTON_L1.toLong())

        actual val ButtonR1: Key
            get() = Key(AKEYCODE_BUTTON_R1.toLong())

        actual val ButtonL2: Key
            get() = Key(AKEYCODE_BUTTON_L2.toLong())

        actual val ButtonR2: Key
            get() = Key(AKEYCODE_BUTTON_R2.toLong())

        actual val ButtonThumbLeft: Key
            get() = Key(AKEYCODE_BUTTON_THUMBL.toLong())

        actual val ButtonThumbRight: Key
            get() = Key(AKEYCODE_BUTTON_THUMBR.toLong())

        actual val ButtonStart: Key
            get() = Key(AKEYCODE_BUTTON_START.toLong())

        actual val ButtonSelect: Key
            get() = Key(AKEYCODE_BUTTON_SELECT.toLong())

        actual val ButtonMode: Key
            get() = Key(AKEYCODE_BUTTON_MODE.toLong())

        actual val Button1: Key
            get() = Key(AKEYCODE_BUTTON_1.toLong())

        actual val Button2: Key
            get() = Key(AKEYCODE_BUTTON_2.toLong())

        actual val Button3: Key
            get() = Key(AKEYCODE_BUTTON_3.toLong())

        actual val Button4: Key
            get() = Key(AKEYCODE_BUTTON_4.toLong())

        actual val Button5: Key
            get() = Key(AKEYCODE_BUTTON_5.toLong())

        actual val Button6: Key
            get() = Key(AKEYCODE_BUTTON_6.toLong())

        actual val Button7: Key
            get() = Key(AKEYCODE_BUTTON_7.toLong())

        actual val Button8: Key
            get() = Key(AKEYCODE_BUTTON_8.toLong())

        actual val Button9: Key
            get() = Key(AKEYCODE_BUTTON_9.toLong())

        actual val Button10: Key
            get() = Key(AKEYCODE_BUTTON_10.toLong())

        actual val Button11: Key
            get() = Key(AKEYCODE_BUTTON_11.toLong())

        actual val Button12: Key
            get() = Key(AKEYCODE_BUTTON_12.toLong())

        actual val Button13: Key
            get() = Key(AKEYCODE_BUTTON_13.toLong())

        actual val Button14: Key
            get() = Key(AKEYCODE_BUTTON_14.toLong())

        actual val Button15: Key
            get() = Key(AKEYCODE_BUTTON_15.toLong())

        actual val Button16: Key
            get() = Key(AKEYCODE_BUTTON_16.toLong())

        actual val Forward: Key
            get() = Key(AKEYCODE_FORWARD.toLong())

        actual val F1: Key
            get() = Key(AKEYCODE_F1.toLong())

        actual val F2: Key
            get() = Key(AKEYCODE_F2.toLong())

        actual val F3: Key
            get() = Key(AKEYCODE_F3.toLong())

        actual val F4: Key
            get() = Key(AKEYCODE_F4.toLong())

        actual val F5: Key
            get() = Key(AKEYCODE_F5.toLong())

        actual val F6: Key
            get() = Key(AKEYCODE_F6.toLong())

        actual val F7: Key
            get() = Key(AKEYCODE_F7.toLong())

        actual val F8: Key
            get() = Key(AKEYCODE_F8.toLong())

        actual val F9: Key
            get() = Key(AKEYCODE_F9.toLong())

        actual val F10: Key
            get() = Key(AKEYCODE_F10.toLong())

        actual val F11: Key
            get() = Key(AKEYCODE_F11.toLong())

        actual val F12: Key
            get() = Key(AKEYCODE_F12.toLong())

        actual val NumLock: Key
            get() = Key(AKEYCODE_NUM_LOCK.toLong())

        actual val NumPad0: Key
            get() = Key(AKEYCODE_NUMPAD_0.toLong())

        actual val NumPad1: Key
            get() = Key(AKEYCODE_NUMPAD_1.toLong())

        actual val NumPad2: Key
            get() = Key(AKEYCODE_NUMPAD_2.toLong())

        actual val NumPad3: Key
            get() = Key(AKEYCODE_NUMPAD_3.toLong())

        actual val NumPad4: Key
            get() = Key(AKEYCODE_NUMPAD_4.toLong())

        actual val NumPad5: Key
            get() = Key(AKEYCODE_NUMPAD_5.toLong())

        actual val NumPad6: Key
            get() = Key(AKEYCODE_NUMPAD_6.toLong())

        actual val NumPad7: Key
            get() = Key(AKEYCODE_NUMPAD_7.toLong())

        actual val NumPad8: Key
            get() = Key(AKEYCODE_NUMPAD_8.toLong())

        actual val NumPad9: Key
            get() = Key(AKEYCODE_NUMPAD_9.toLong())

        actual val NumPadDivide: Key
            get() = Key(AKEYCODE_NUMPAD_DIVIDE.toLong())

        actual val NumPadMultiply: Key
            get() = Key(AKEYCODE_NUMPAD_MULTIPLY.toLong())

        actual val NumPadSubtract: Key
            get() = Key(AKEYCODE_NUMPAD_SUBTRACT.toLong())

        actual val NumPadAdd: Key
            get() = Key(AKEYCODE_NUMPAD_ADD.toLong())

        actual val NumPadDot: Key
            get() = Key(AKEYCODE_NUMPAD_DOT.toLong())

        actual val NumPadComma: Key
            get() = Key(AKEYCODE_NUMPAD_COMMA.toLong())

        actual val NumPadEnter: Key
            get() = Key(AKEYCODE_NUMPAD_ENTER.toLong())

        actual val NumPadEquals: Key
            get() = Key(AKEYCODE_NUMPAD_EQUALS.toLong())

        actual val NumPadLeftParenthesis: Key
            get() = Key(AKEYCODE_NUMPAD_LEFT_PAREN.toLong())

        actual val NumPadRightParenthesis: Key
            get() = Key(AKEYCODE_NUMPAD_RIGHT_PAREN.toLong())

        actual val MediaPlay: Key
            get() = Key(AKEYCODE_MEDIA_PLAY.toLong())

        actual val MediaPause: Key
            get() = Key(AKEYCODE_MEDIA_PAUSE.toLong())

        actual val MediaPlayPause: Key
            get() = Key(AKEYCODE_MEDIA_PLAY_PAUSE.toLong())

        actual val MediaStop: Key
            get() = Key(AKEYCODE_MEDIA_STOP.toLong())

        actual val MediaRecord: Key
            get() = Key(AKEYCODE_MEDIA_RECORD.toLong())

        actual val MediaNext: Key
            get() = Key(AKEYCODE_MEDIA_NEXT.toLong())

        actual val MediaPrevious: Key
            get() = Key(AKEYCODE_MEDIA_PREVIOUS.toLong())

        actual val MediaRewind: Key
            get() = Key(AKEYCODE_MEDIA_REWIND.toLong())

        actual val MediaFastForward: Key
            get() = Key(AKEYCODE_MEDIA_FAST_FORWARD.toLong())

        actual val MediaClose: Key
            get() = Key(AKEYCODE_MEDIA_CLOSE.toLong())

        actual val MediaAudioTrack: Key
            get() = Key(AKEYCODE_MEDIA_AUDIO_TRACK.toLong())

        actual val MediaEject: Key
            get() = Key(AKEYCODE_MEDIA_EJECT.toLong())

        actual val MediaTopMenu: Key
            get() = Key(AKEYCODE_MEDIA_TOP_MENU.toLong())

        actual val MediaSkipForward: Key
            get() = Key(AKEYCODE_MEDIA_SKIP_FORWARD.toLong())

        actual val MediaSkipBackward: Key
            get() = Key(AKEYCODE_MEDIA_SKIP_BACKWARD.toLong())

        actual val MediaStepForward: Key
            get() = Key(AKEYCODE_MEDIA_STEP_FORWARD.toLong())

        actual val MediaStepBackward: Key
            get() = Key(AKEYCODE_MEDIA_STEP_BACKWARD.toLong())

        actual val MicrophoneMute: Key
            get() = Key(AKEYCODE_MUTE.toLong())

        actual val VolumeMute: Key
            get() = Key(AKEYCODE_VOLUME_MUTE.toLong())

        actual val Info: Key
            get() = Key(AKEYCODE_INFO.toLong())

        actual val ChannelUp: Key
            get() = Key(AKEYCODE_CHANNEL_UP.toLong())

        actual val ChannelDown: Key
            get() = Key(AKEYCODE_CHANNEL_DOWN.toLong())

        actual val ZoomIn: Key
            get() = Key(AKEYCODE_ZOOM_IN.toLong())

        actual val ZoomOut: Key
            get() = Key(AKEYCODE_ZOOM_OUT.toLong())

        actual val Tv: Key
            get() = Key(AKEYCODE_TV.toLong())

        actual val Window: Key
            get() = Key(AKEYCODE_WINDOW.toLong())

        actual val Guide: Key
            get() = Key(AKEYCODE_GUIDE.toLong())

        actual val Dvr: Key
            get() = Key(AKEYCODE_DVR.toLong())

        actual val Bookmark: Key
            get() = Key(AKEYCODE_BOOKMARK.toLong())

        actual val Captions: Key
            get() = Key(AKEYCODE_CAPTIONS.toLong())

        actual val Settings: Key
            get() = Key(AKEYCODE_SETTINGS.toLong())

        actual val TvPower: Key
            get() = Key(AKEYCODE_TV_POWER.toLong())

        actual val TvInput: Key
            get() = Key(AKEYCODE_TV_INPUT.toLong())

        actual val SetTopBoxPower: Key
            get() = Key(AKEYCODE_STB_POWER.toLong())

        actual val SetTopBoxInput: Key
            get() = Key(AKEYCODE_STB_INPUT.toLong())

        actual val AvReceiverPower: Key
            get() = Key(AKEYCODE_AVR_POWER.toLong())

        actual val AvReceiverInput: Key
            get() = Key(AKEYCODE_AVR_INPUT.toLong())

        actual val ProgramRed: Key
            get() = Key(AKEYCODE_PROG_RED.toLong())

        actual val ProgramGreen: Key
            get() = Key(AKEYCODE_PROG_GREEN.toLong())

        actual val ProgramYellow: Key
            get() = Key(AKEYCODE_PROG_YELLOW.toLong())

        actual val ProgramBlue: Key
            get() = Key(AKEYCODE_PROG_BLUE.toLong())

        actual val AppSwitch: Key
            get() = Key(AKEYCODE_APP_SWITCH.toLong())

        actual val LanguageSwitch: Key
            get() = Key(AKEYCODE_LANGUAGE_SWITCH.toLong())

        actual val MannerMode: Key
            get() = Key(AKEYCODE_MANNER_MODE.toLong())

        actual val Toggle2D3D: Key
            get() = Key(AKEYCODE_3D_MODE.toLong())

        actual val Contacts: Key
            get() = Key(AKEYCODE_CONTACTS.toLong())

        actual val Calendar: Key
            get() = Key(AKEYCODE_CALENDAR.toLong())

        actual val Music: Key
            get() = Key(AKEYCODE_MUSIC.toLong())

        actual val Calculator: Key
            get() = Key(AKEYCODE_CALCULATOR.toLong())

        actual val ZenkakuHankaru: Key
            get() = Key(AKEYCODE_ZENKAKU_HANKAKU.toLong())

        actual val Eisu: Key
            get() = Key(AKEYCODE_EISU.toLong())

        actual val Muhenkan: Key
            get() = Key(AKEYCODE_MUHENKAN.toLong())

        actual val Henkan: Key
            get() = Key(AKEYCODE_HENKAN.toLong())

        actual val KatakanaHiragana: Key
            get() = Key(AKEYCODE_KATAKANA_HIRAGANA.toLong())

        actual val Yen: Key
            get() = Key(AKEYCODE_YEN.toLong())

        actual val Ro: Key
            get() = Key(AKEYCODE_RO.toLong())

        actual val Kana: Key
            get() = Key(AKEYCODE_KANA.toLong())

        actual val Assist: Key
            get() = Key(AKEYCODE_ASSIST.toLong())

        actual val BrightnessDown: Key
            get() = Key(AKEYCODE_BRIGHTNESS_DOWN.toLong())

        actual val BrightnessUp: Key
            get() = Key(AKEYCODE_BRIGHTNESS_UP.toLong())

        actual val Sleep: Key
            get() = Key(AKEYCODE_SLEEP.toLong())

        actual val WakeUp: Key
            get() = Key(AKEYCODE_WAKEUP.toLong())

        actual val SoftSleep: Key
            get() = Key(AKEYCODE_SOFT_SLEEP.toLong())

        actual val Pairing: Key
            get() = Key(AKEYCODE_PAIRING.toLong())

        actual val LastChannel: Key
            get() = Key(AKEYCODE_LAST_CHANNEL.toLong())

        actual val TvDataService: Key
            get() = Key(AKEYCODE_TV_DATA_SERVICE.toLong())

        actual val VoiceAssist: Key
            get() = Key(AKEYCODE_VOICE_ASSIST.toLong())

        actual val TvRadioService: Key
            get() = Key(AKEYCODE_TV_RADIO_SERVICE.toLong())

        actual val TvTeletext: Key
            get() = Key(AKEYCODE_TV_TELETEXT.toLong())

        actual val TvNumberEntry: Key
            get() = Key(AKEYCODE_TV_NUMBER_ENTRY.toLong())

        actual val TvTerrestrialAnalog: Key
            get() = Key(AKEYCODE_TV_TERRESTRIAL_ANALOG.toLong())

        actual val TvTerrestrialDigital: Key
            get() = Key(AKEYCODE_TV_TERRESTRIAL_DIGITAL.toLong())

        actual val TvSatellite: Key
            get() = Key(AKEYCODE_TV_SATELLITE.toLong())

        actual val TvSatelliteBs: Key
            get() = Key(AKEYCODE_TV_SATELLITE_BS.toLong())

        actual val TvSatelliteCs: Key
            get() = Key(AKEYCODE_TV_SATELLITE_CS.toLong())

        actual val TvSatelliteService: Key
            get() = Key(AKEYCODE_TV_SATELLITE_SERVICE.toLong())

        actual val TvNetwork: Key
            get() = Key(AKEYCODE_TV_NETWORK.toLong())

        actual val TvAntennaCable: Key
            get() = Key(AKEYCODE_TV_ANTENNA_CABLE.toLong())

        actual val TvInputHdmi1: Key
            get() = Key(AKEYCODE_TV_INPUT_HDMI_1.toLong())

        actual val TvInputHdmi2: Key
            get() = Key(AKEYCODE_TV_INPUT_HDMI_2.toLong())

        actual val TvInputHdmi3: Key
            get() = Key(AKEYCODE_TV_INPUT_HDMI_3.toLong())

        actual val TvInputHdmi4: Key
            get() = Key(AKEYCODE_TV_INPUT_HDMI_4.toLong())

        actual val TvInputComposite1: Key
            get() = Key(AKEYCODE_TV_INPUT_COMPOSITE_1.toLong())

        actual val TvInputComposite2: Key
            get() = Key(AKEYCODE_TV_INPUT_COMPOSITE_2.toLong())

        actual val TvInputComponent1: Key
            get() = Key(AKEYCODE_TV_INPUT_COMPONENT_1.toLong())

        actual val TvInputComponent2: Key
            get() = Key(AKEYCODE_TV_INPUT_COMPONENT_2.toLong())

        actual val TvInputVga1: Key
            get() = Key(AKEYCODE_TV_INPUT_VGA_1.toLong())

        actual val TvAudioDescription: Key
            get() = Key(AKEYCODE_TV_AUDIO_DESCRIPTION.toLong())

        actual val TvAudioDescriptionMixingVolumeUp: Key
            get() = Key(AKEYCODE_TV_AUDIO_DESCRIPTION_MIX_UP.toLong())

        actual val TvAudioDescriptionMixingVolumeDown: Key
            get() = Key(AKEYCODE_TV_AUDIO_DESCRIPTION_MIX_DOWN.toLong())

        actual val TvZoomMode: Key
            get() = Key(AKEYCODE_TV_ZOOM_MODE.toLong())

        actual val TvContentsMenu: Key
            get() = Key(AKEYCODE_TV_CONTENTS_MENU.toLong())

        actual val TvMediaContextMenu: Key
            get() = Key(AKEYCODE_TV_MEDIA_CONTEXT_MENU.toLong())

        actual val TvTimerProgramming: Key
            get() = Key(AKEYCODE_TV_TIMER_PROGRAMMING.toLong())

        actual val StemPrimary: Key
            get() = Key(AKEYCODE_STEM_PRIMARY.toLong())

        actual val Stem1: Key
            get() = Key(AKEYCODE_STEM_1.toLong())

        actual val Stem2: Key
            get() = Key(AKEYCODE_STEM_2.toLong())

        actual val Stem3: Key
            get() = Key(AKEYCODE_STEM_3.toLong())

        actual val AllApps: Key
            get() = Key(AKEYCODE_ALL_APPS.toLong())

        actual val Refresh: Key
            get() = Key(AKEYCODE_REFRESH.toLong())

        actual val ThumbsUp: Key
            get() = Key(AKEYCODE_THUMBS_UP.toLong())

        actual val ThumbsDown: Key
            get() = Key(AKEYCODE_THUMBS_DOWN.toLong())

        actual val ProfileSwitch: Key
            get() = Key(AKEYCODE_PROFILE_SWITCH.toLong())

        actual val NumPadDirectionUp: Key
            get() = Key(-1000000001)

        actual val NumPadDirectionDown: Key
            get() = Key(-1000000002)

        actual val NumPadDirectionLeft: Key
            get() = Key(-1000000003)

        actual val NumPadDirectionRight: Key
            get() = Key(-1000000004)

        actual val NumPadMoveHome: Key
            get() = Key(-1000000005)

        actual val NumPadMoveEnd: Key
            get() = Key(-1000000006)

        actual val NumPadPageUp: Key
            get() = Key(-1000000007)

        actual val NumPadPageDown: Key
            get() = Key(-1000000008)

        actual val NumPadInsert: Key
            get() = Key(-1000000009)

        actual val NumPadDelete: Key
            get() = Key(-1000000010)
    }

    actual override fun toString(): String = "Key code: $keyCode"
}
