FROM mcr.microsoft.com/dotnet/sdk:10.0 AS build
WORKDIR /src
COPY src/MyMenu.Backup/MyMenu.Backup.csproj src/MyMenu.Backup/
RUN dotnet restore src/MyMenu.Backup/MyMenu.Backup.csproj
COPY src/MyMenu.Backup/ src/MyMenu.Backup/
RUN dotnet publish src/MyMenu.Backup/MyMenu.Backup.csproj -c Release -o /app --no-restore

FROM mcr.microsoft.com/dotnet/aspnet:10.0
WORKDIR /app
COPY --from=build /app .
ENV ASPNETCORE_URLS=http://+:8080
EXPOSE 8080
ENTRYPOINT ["dotnet", "MyMenu.Backup.dll"]
