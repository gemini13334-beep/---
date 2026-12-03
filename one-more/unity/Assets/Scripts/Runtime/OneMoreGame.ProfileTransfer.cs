using System;
using OneMore.Core;
using UnityEngine;

namespace OneMore.UnityPort
{
    public sealed partial class OneMoreGame
    {
        private bool profileTransferOpen;
        private bool awaitingDocument;

        private void ShowProfileTransfer(string feedback = "")
        {
            NewPage(true);
            profileTransferOpen = true;
            Section("05.1  /  СИСТЕМА", "Сохранения", "Перенос и резервные копии профиля");
            ScrollBody(645);
            Label(feedback, 229, 54, 22);
            awaitingDocument = AndroidProfileDocuments.IsPending();
            if (awaitingDocument)
                return;
            Row("01", "Импортировать", "ВЫБРАТЬ ФАЙЛ ПРОФИЛЯ", 297, () => OpenProfileDocument(false));
            Row("02", "Экспортировать", "СОХРАНИТЬ КОПИЮ ПРОФИЛЯ", 411, () => OpenProfileDocument(true));
            if (Profile.TryReadBeforeImport(profilePath, catalog, out Profile previous))
                Row("03", "Восстановить", "ВЕРНУТЬ ПРОФИЛЬ ДО ИМПОРТА", 525, () => PreviewProfile(previous));
            Back("К настройкам", ShowSettings);
        }

        private void OpenProfileDocument(bool export)
        {
            byte[] document = export ? profile.ExportDocument() : null;
            if (document != null && document.Length > Profile.MaxDocumentBytes)
            {
                ShowProfileTransfer("ПРОФИЛЬ СЛИШКОМ ВЕЛИК ДЛЯ ЭКСПОРТА");
                return;
            }
            if (!AndroidProfileDocuments.Open(document))
            {
                ShowProfileTransfer("НЕ УДАЛОСЬ ОТКРЫТЬ ВЫБОР ФАЙЛА");
                return;
            }
            ShowProfileTransfer("ОЖИДАНИЕ ФАЙЛА");
        }

        private void PollProfileTransfer()
        {
            if (!profileTransferOpen || !awaitingDocument)
                return;
            string[] reply = AndroidProfileDocuments.TakeResult();
            if (reply == null)
                return;
            awaitingDocument = false;
            switch (reply[0])
            {
                case "import":
                    try
                    {
                        if (Profile.TryReadDocument(Convert.FromBase64String(reply[1]), catalog, out Profile incoming))
                        {
                            PreviewProfile(incoming);
                            return;
                        }
                    }
                    catch (FormatException) { }
                    ShowProfileTransfer("ФАЙЛ НЕ УДАЛОСЬ ПРОЧИТАТЬ КАК ПРОФИЛЬ ONE MORE");
                    break;
                case "export":
                    ShowProfileTransfer("КОПИЯ ПРОФИЛЯ СОХРАНЕНА");
                    break;
                case "cancelled":
                    ShowProfileTransfer();
                    break;
                case "too-large":
                    ShowProfileTransfer("ДОПУСТИМЫЙ РАЗМЕР ФАЙЛА — ДО 64 КБ");
                    break;
                default:
                    ShowProfileTransfer("НЕ УДАЛОСЬ ПОЛУЧИТЬ ДОСТУП К ФАЙЛУ");
                    break;
            }
        }

        private void PreviewProfile(Profile incoming)
        {
            NewPage(true);
            Section("05.2  /  СИСТЕМА", "Замена профиля", "Проверь данные перед заменой");
            Metric(Top(page, "Текущий профиль", 0, 1, 244, 145, 36, 36),
                "ТЕКУЩИЙ ПРОФИЛЬ", ProfileSummary(profile), 25);
            Metric(Top(page, "Выбранный профиль", 0, 1, 405, 145, 36, 36),
                "ВЫБРАННЫЙ ПРОФИЛЬ", ProfileSummary(incoming), 25);
            Label("Перед заменой игра сохранит предыдущий профиль", 566, 62, 20);
            Button("Заменить профиль", 652, () =>
            {
                incoming.CheckpointOwner = Guid.NewGuid().ToString("N");
                if (!incoming.TryInstall(profilePath, catalog, profile))
                {
                    ShowProfileTransfer("НЕ УДАЛОСЬ ЗАМЕНИТЬ ПРОФИЛЬ");
                    return;
                }
                profile = incoming;
                pendingCheckpoint = null;
                DiscardCheckpoint();
                lastResult = "ПРОФИЛЬ ЗАГРУЖЕН";
                ShowMenu();
            }, true);
            Back("Отмена", () => ShowProfileTransfer());
        }

        private string ProfileSummary(Profile value) =>
            catalog.heroes[value.Selected].name + "  ·  УР. " + value.HunterLevel +
            "\nКРЕДИТЫ " + value.Credits + "  ·  РЕКОРД " + value.Best;
    }
}
