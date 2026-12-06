// 機能見直し-1-#17 指導メモ: 「メモを書く」「編集」「変更の履歴」で入力欄・履歴を開閉し、削除の前に確認する
(function () {
  'use strict';
  document.querySelectorAll('[data-coach-toggle]').forEach(function (btn) {
    btn.addEventListener('click', function () {
      var target = document.getElementById(btn.getAttribute('data-coach-toggle'));
      if (!target) return;
      target.hidden = !target.hidden;
      if (!target.hidden) {
        var input = target.querySelector('textarea');
        if (input) input.focus();
      }
    });
  });
  document.querySelectorAll('form[data-coach-confirm]').forEach(function (form) {
    form.addEventListener('submit', function (e) {
      if (!window.confirm(form.getAttribute('data-coach-confirm'))) e.preventDefault();
    });
  });
})();
