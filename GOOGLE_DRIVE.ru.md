# Google Drive для INDEX_IT

1. В [Google Cloud Console](https://console.cloud.google.com/projectcreate) создай проект INDEX_IT или выбери существующий. Проверь, что все следующие страницы открыты в одном проекте.
2. Включи [Google Drive API](https://console.cloud.google.com/apis/library/drive.googleapis.com).
3. В [Google Auth Platform](https://console.cloud.google.com/auth/branding) нажми Get started, укажи название INDEX_IT, почту поддержки и контактную почту. Для личного Gmail выбери External.
4. В [Audience](https://console.cloud.google.com/auth/audience) оставь Testing и добавь свой Google-аккаунт в Test users.
5. В [Data Access](https://console.cloud.google.com/auth/scopes) выбери Add or remove scopes. Добавь https://www.googleapis.com/auth/drive.appdata и сохрани. Это доступ к скрытым данным данного приложения.
6. В [Clients](https://console.cloud.google.com/auth/clients) нажми Create client, выбери Android. Укажи имя INDEX_IT Android и следующие значения.

| Поле | Значение |
| --- | --- |
| Package name | dev.folio.library |
| SHA-1 | 8A:FA:9B:77:32:3B:05:23:A1:13:04:BF:E6:CF:FB:1F:07:77:EF:7F |

7. Нажми Create. Для этой сборки достаточно регистрации Android-клиента. Не отправляй ключ подписи, пароли, OAuth-секреты или токены.
8. Сохрани отдельный ZIP через «Экспорт библиотеки». В профиле включи «Синхронизация с Google» и разреши доступ тестовому аккаунту.
9. Для проверки на втором устройстве используй ту же подписанную сборку и тот же аккаунт. Включи синхронизацию и открой приложение. После изменения записи сверни и снова открой приложение на первом устройстве, затем на втором.

В версии 1.6 синхронизация выполняется при включении и возвращении в приложение. При конфликте сохраняются обе версии записи. Удаления автоматически не распространяются на другие устройства. Если телефон полностью пуст, данные восстанавливаются из облака. Перед изменением местных записей приложение сохраняет одну предыдущую копию. Для ручного восстановления выключи синхронизацию и выбери «Копия до синхронизации» в профиле. Импорт заменяет совпадающие записи по ID и сохраняет остальные.

Файл хранится в appDataFolder и не отображается среди обычных документов. В режиме Testing доступ ограничен тестовыми пользователями. Для других пользователей подготовь публикацию OAuth-приложения в Audience. При смене сертификата подписи потребуется регистрация нового Android-клиента в том же проекте.

[Настройка согласия Google](https://developers.google.com/workspace/guides/configure-oauth-consent) · [Android OAuth](https://developers.google.com/workspace/guides/create-credentials) · [Данные приложения в Drive](https://developers.google.com/workspace/drive/api/guides/appdata)
