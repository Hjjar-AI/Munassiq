'use strict';
// Link secrets stay in the fragment, which is not sent in HTTP requests.
const values = new URLSearchParams(window.location.hash.slice(1));
const token = values.get('token');
const purpose = values.get('purpose');
history.replaceState(null, '', window.location.pathname);
const actions = {
    verify: {path: '/api/v1/auth/verification/confirm/', title: ['تأكيد بريدك الإلكتروني', 'Verify your email'],
        help: ['اضغط الزر لتأكيد أن هذا البريد لك.', 'Press the button to confirm that this address is yours.'],
        submit: ['تأكيد البريد', 'Verify email'], done: ['تم تأكيد بريدك. عُد إلى التطبيق، أو سجّل الدخول هنا.', 'Your email is verified. Return to the app, or sign in here.']},
    reset: {path: '/api/v1/auth/password/reset/', title: ['اختر كلمة مرور جديدة', 'Choose a new password'],
        help: ['سيُسجَّل خروجك من جميع الأجهزة.', 'You will be signed out on all devices.'],
        submit: ['حفظ كلمة المرور', 'Save password'], done: ['تغيّرت كلمة المرور. سجّل الدخول بها.', 'Your password was changed. Sign in with the new one.']},
    change_email: {path: '/api/v1/me/email/confirm/', title: ['تأكيد البريد الجديد', 'Confirm your new email'],
        help: ['اضغط الزر لاستخدام هذا البريد في حسابك.', 'Press the button to use this address for your account.'],
        submit: ['تأكيد البريد', 'Confirm email'], done: ['تغيّر بريدك. سجّل الدخول به.', 'Your email was changed. Sign in with the new address.']},
};
const action = Object.hasOwn(actions, purpose ?? '') ? actions[purpose] : null;
const form = document.getElementById('confirmation');
const result = document.getElementById('result');
const password = document.getElementById('password');
const submit = document.getElementById('submit');

// Arabic first, then English on its own left-to-right line.
function bilingual(element, [arabic, english]) {
    element.replaceChildren(arabic);
    if (!english) return;
    const second = document.createElement('span');
    second.lang = 'en';
    second.dir = 'ltr';
    second.style.display = 'block';
    second.textContent = english;
    element.append(second);
}
function report(pair, failed = false) {
    bilingual(result, pair);
    result.classList.toggle('warn', failed);
    result.hidden = false;
}
// API errors are {"detail": "…"} or {"field": ["…"]}, in one language: the browser's.
const language = navigator.languages.some(value => value.toLowerCase().startsWith('ar')) ? 'ar' : 'en';
function messages(value) {
    if (Array.isArray(value)) return value.flatMap(messages);
    if (value && typeof value === 'object') return Object.values(value).flatMap(messages);
    return value ? [String(value)] : [];
}
if (action) {
    bilingual(document.getElementById('heading'), action.title);
    bilingual(document.getElementById('help'), action.help);
    submit.textContent = action.submit.join(' / ');
}
if (purpose === 'reset') {
    document.getElementById('password-field').hidden = false;
    password.required = true;
    document.getElementById('reveal').addEventListener('change', event => { password.type = event.target.checked ? 'text' : 'password'; });
}
if (!token || !action) {
    form.hidden = true;
    report(['الرابط غير صالح أو غير مكتمل. افتح الرابط من الرسالة مباشرةً، أو اطلب رابطاً جديداً.',
        'This link is invalid or incomplete. Open it directly from the email, or request a new one.'], true);
}
form.addEventListener('submit', async (event) => {
    event.preventDefault();
    submit.disabled = true;
    try {
        const response = await fetch(action.path, {method: 'POST', credentials: 'omit',
            headers: {'Content-Type': 'application/json', 'Accept-Language': language},
            body: JSON.stringify(purpose === 'reset' ? {token, password: password.value} : {token})});
        if (response.ok) {
            form.hidden = true;
            document.getElementById('help').hidden = true;
            report(action.done);
            document.getElementById('next').hidden = false;
        } else {
            const text = messages(await response.json().catch(() => null)).join(' ');
            report(text ? [text] : ['تعذر إكمال الطلب. حاول مجدداً.', 'This could not be completed. Try again.'], true);
        }
    } catch {
        report(['تعذر الاتصال. حاول مجدداً.', 'Unable to connect. Try again.'], true);
    } finally {
        submit.disabled = false;
    }
});
