### Запуск из докер образа
Настройки джобы лежат в .github/workflows/ci-cd.yml

При пуше или пул реквесте запускается mvn -B clean verify на java 21
Мэйвен собирает проект, запускает тесты и чекстайл

Зависимости мэйвен кэшируются между запусками
Jarник и отчеты можно скачать во вкладке Actions

Скачать образ из ГХ registry и запустить приложение:
```bash
docker pull ghcr.io/powerpride/gitactionhw:СЮДА ЗАПИЛИТЬ СВОЙ ТЭГ ИЗ PACKAGES
docker run --rm -it ghcr.io/powerpride/gitactionhw:СЮДА ЗАПИЛИТЬ СВОЙ ТЭГ ИЗ PACKAGES
```

в приложении введи help чтобы посмотреть команды и для выхода exit