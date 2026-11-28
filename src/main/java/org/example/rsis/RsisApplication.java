package org.example.rsis;

import jakarta.validation.Validation;

import jakarta.persistence.EntityManagerFactory;
import okhttp3.Cache;
import okhttp3.OkHttpClient;
import org.example.rsis.bootstrap.AppExecutors;
import org.example.rsis.bootstrap.AppPaths;
import org.example.rsis.bootstrap.DatabaseBootstrap;
import org.example.rsis.bootstrap.DatabaseInitFailure;
import org.example.rsis.bootstrap.KakaoMapSettings;
import org.example.rsis.bootstrap.PackagedNotices;
import org.example.rsis.bootstrap.ShutdownCoordinator;
import org.example.rsis.bootstrap.SingleInstanceLock;
import org.example.rsis.bootstrap.StartupDiagnostics;
import org.example.rsis.domain.settings.ResolvedTheme;
import org.example.rsis.domain.settings.ThemeMode;
import org.example.rsis.infrastructure.persistence.PersistenceEntities;
import org.example.rsis.infrastructure.persistence.entity.SysPropEntity;
import org.example.rsis.infrastructure.map.LoopbackMapHttpServer;
import org.example.rsis.infrastructure.media.DefaultImageService;
import org.example.rsis.infrastructure.system.WindowsMacOsThemeDetector;
import org.example.rsis.application.store.StoreDetailService;
import org.example.rsis.application.store.StoreSearchService;
import org.example.rsis.application.store.StoreRecommendService;
import org.example.rsis.application.store.BookmarkService;
import org.example.rsis.application.sync.CatalogImportService;
import org.example.rsis.application.sync.PublicDataSyncService;
import org.example.rsis.application.sync.SourceMergeReviewService;
import org.example.rsis.application.sync.StoreMergeService;
import org.example.rsis.application.store.AdminStoreService;
import org.example.rsis.application.store.AdminStoreDetailService;
import org.example.rsis.application.port.external.SourcePayloadDecoder;
import org.example.rsis.domain.sync.DefaultSourcePriority;
import org.example.rsis.application.review.ReviewService;
import org.example.rsis.application.settings.ThemeService;
import org.example.rsis.application.security.AuthService;
import org.example.rsis.application.security.AccessGuard;
import org.example.rsis.application.security.AccountService;
import org.example.rsis.application.security.AdminApiSettingsService;
import org.example.rsis.application.security.ApiCredentialResolver;
import org.example.rsis.application.security.MemberAdminService;
import org.example.rsis.application.security.PasswordHasher;
import org.example.rsis.application.security.RegistrationService;
import org.example.rsis.domain.account.UserSession;
import org.example.rsis.domain.sync.PublicDataSource;
import org.example.rsis.infrastructure.external.datago.BusanExemplaryResponseParser;
import org.example.rsis.infrastructure.external.datago.BusanFoodResponseParser;
import org.example.rsis.infrastructure.external.datago.BusanKidsCardResponseParser;
import org.example.rsis.infrastructure.external.datago.DatagoProvider;
import org.example.rsis.infrastructure.external.datago.DatagoTransport;
import org.example.rsis.infrastructure.external.datago.QuerySpec;
import org.example.rsis.application.port.external.PublicDataProvider;
import org.example.rsis.infrastructure.persistence.repository.JpaAccountRepository;
import org.example.rsis.infrastructure.persistence.repository.JpaAdminStoreRepository;
import org.example.rsis.infrastructure.persistence.repository.JpaLoginAccountRepository;
import org.example.rsis.infrastructure.persistence.repository.JpaMemberAdminRepository;
import org.example.rsis.infrastructure.persistence.repository.JpaApiCredentialRepository;
import org.example.rsis.infrastructure.persistence.repository.JpaBookmarkRepository;
import org.example.rsis.infrastructure.persistence.repository.JpaReviewRepository;
import org.example.rsis.infrastructure.persistence.repository.JpaStoreDetailRepository;
import org.example.rsis.infrastructure.persistence.repository.JpaStoreCatalogRepository;
import org.example.rsis.infrastructure.persistence.repository.JpaSyncRunRepository;
import org.example.rsis.infrastructure.persistence.repository.JpaThemePreferenceRepository;
import org.example.rsis.ui.screens.detail.StoreDetailController;
import org.example.rsis.ui.screens.detail.StoreDetailScreen;
import org.example.rsis.ui.screens.detail.ReviewComposer;
import org.example.rsis.ui.screens.bookmark.BookmarkController;
import org.example.rsis.ui.screens.detail.StoreDetailState;
import org.example.rsis.domain.store.KakaoMapLinks;
import org.example.rsis.infrastructure.persistence.JpaTransactionRunner;
import org.example.rsis.infrastructure.persistence.repository.JpaStoreQueryRepository;
import org.example.rsis.infrastructure.system.DesktopBrowserOpener;
import org.example.rsis.ui.components.widget.KakaoMapPanel;
import org.example.rsis.ui.navigation.CardLayoutRouter;
import org.example.rsis.ui.navigation.NavigationRouter;
import org.example.rsis.ui.navigation.ScreenLifecycle;
import org.example.rsis.ui.screens.about.LicensesScreen;
import org.example.rsis.ui.screens.auth.AccountScreen;
import org.example.rsis.ui.screens.auth.AccountReviewController;
import org.example.rsis.ui.screens.auth.LoginController;
import org.example.rsis.ui.screens.auth.LoginScreen;
import org.example.rsis.ui.screens.auth.SignUpController;
import org.example.rsis.ui.screens.auth.SignUpScreen;
import org.example.rsis.ui.screens.explore.ExploreController;
import org.example.rsis.ui.screens.explore.ExploreScreen;
import org.example.rsis.ui.screens.explore.ExploreState;
import org.example.rsis.ui.screens.recommend.RecommendController;
import org.example.rsis.ui.screens.recommend.RecommendScreen;
import org.example.rsis.ui.screens.recommend.RecommendState;
import org.example.rsis.ui.screens.settings.SettingsScreen;
import org.example.rsis.ui.screens.settings.AdminApiSettingsController;
import org.example.rsis.ui.screens.settings.ThemeController;
import org.example.rsis.ui.screens.startup.StartupDiagnostic;
import org.example.rsis.ui.screens.startup.StartupDiagnosticDialog;
import org.example.rsis.ui.screens.sync.DataSyncScreen;
import org.example.rsis.ui.screens.sync.MergeReviewController;
import org.example.rsis.ui.screens.sync.SyncBoard;
import org.example.rsis.ui.screens.sync.SyncHistoryController;
import org.example.rsis.ui.components.widget.DefaultAdminBanner;
import org.example.rsis.ui.screens.auth.AccountController;
import org.example.rsis.ui.screens.admin.AdminStoresController;
import org.example.rsis.ui.screens.admin.AdminStoresScreen;
import org.example.rsis.ui.screens.admin.AdminStoreDetailController;
import org.example.rsis.ui.screens.admin.AdminStoreDetailScreen;
import org.example.rsis.ui.screens.admin.MemberAdminController;
import org.example.rsis.ui.screens.admin.MemberAdminScreen;
import org.example.rsis.ui.state.EdtStateStore;
import org.example.rsis.ui.navigation.MainFrame;
import org.example.rsis.ui.navigation.NavSection;
import org.example.rsis.ui.navigation.ScreenRoute;
import org.example.rsis.ui.screens.PlaceholderScreen;
import org.example.rsis.ui.theme.AppFonts;
import org.example.rsis.ui.theme.AppIcons;
import org.example.rsis.ui.theme.AppTheme;
import org.example.rsis.ui.theme.AppThemeDefaults;
import org.example.rsis.ui.theme.AppTypography;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.swing.SwingUtilities;
import java.awt.GraphicsEnvironment;
import java.io.IOException;
import java.nio.file.Files;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;
import java.util.function.Predicate;

/**
 * refactor-v2 Fat JAR 진입점.
 *
 * <p>시작 순서: 단일 인스턴스 잠금 → DB 열기 → 서체 로드·OS 테마 판정(시작 스레드) → EDT에서 테마 적용 후 메인 창.
 * 조립이 커지면 {@code ApplicationContext}로 옮긴다.
 */
public final class RsisApplication {

    /** 개발용 테마 지정. RSIS_THEME가 설정돼 있으면 환경변수를 우선 사용한다. */
    public static final String THEME_PROPERTY = "rsis.theme";

    private static final Logger log = LoggerFactory.getLogger(RsisApplication.class);

    /** 프로세스가 끝날 때까지 잠금을 유지하기 위해 참조를 보관한다. */
    private static SingleInstanceLock instanceLock;

    private RsisApplication() {
    }

    public static void main(String[] args) {
        Thread.setDefaultUncaughtExceptionHandler(
                (thread, error) -> log.error("처리되지 않은 예외 ({})", thread.getName(), error));

        AppPaths paths = AppPaths.fromEnvironment();
        log.info("RSIS 시작: DB={}, 앱 홈={}", paths.databaseFile(), paths.appHome());

        try {
            var acquired = SingleInstanceLock.tryAcquire(paths.instanceLockFile());
            if (acquired.isEmpty()) {
                log.warn("이미 실행 중인 인스턴스가 있어 종료합니다: {}", paths.instanceLockFile());
                showStartupDiagnosticAndExit(StartupDiagnostics.appLock(paths));
                return;
            }
            instanceLock = acquired.get();
        } catch (IOException | SecurityException e) {
            log.error("실행 잠금을 열 수 없습니다: {} ({})", paths.instanceLockFile(), e.getClass().getSimpleName());
            showStartupDiagnosticAndExit(StartupDiagnostics.appFolder(paths));
            return;
        }

        EntityManagerFactory emf;
        try {
            emf = new DatabaseBootstrap(paths, PersistenceEntities.ALL).open();
        } catch (DatabaseInitFailure failure) {
            showStartupDiagnosticAndExit(StartupDiagnostics.database(paths, failure));
            return;
        }

        // 리소스 읽기·프로세스 실행은 EDT 밖에서 한다.
        AppTypography typography = AppTypography.from(AppFonts.load());
        AppIcons.load();
        var packagedNotices = PackagedNotices.load();
        String appVersion = RsisApplication.class.getPackage().getImplementationVersion();
        AppExecutors executors = new AppExecutors();
        ShutdownCoordinator shutdown = new ShutdownCoordinator();

        var tx = new JpaTransactionRunner(emf);
        var storeQueries = new JpaStoreQueryRepository(tx);
        var searchService = new StoreSearchService(tx, storeQueries);
        var recommendService = new StoreRecommendService(tx, storeQueries);
        var bookmarkService = new BookmarkService(tx, new JpaBookmarkRepository(tx), Clock.systemUTC());
        var accounts = new JpaLoginAccountRepository(tx);
        var auth = new AuthService(tx, accounts);
        var adminAccess = new AccessGuard(accounts::findActiveRole);
        var apiSettings = new AdminApiSettingsService(tx, adminAccess, new JpaApiCredentialRepository(tx),
                System::getenv, Clock.systemUTC());
        var validatorFactory = Validation.buildDefaultValidatorFactory();
        var registration = new RegistrationService(validatorFactory.getValidator(), tx, accounts,
                new PasswordHasher(), Clock.systemUTC());
        var accountRepository = new JpaAccountRepository(tx);
        var accountService = new AccountService(tx, accountRepository, new PasswordHasher(), Clock.systemUTC());
        var memberAdmin = new MemberAdminService(tx, adminAccess,
                new JpaMemberAdminRepository(tx), accountRepository, Clock.systemUTC());
        // 기본 관리자(admin)가 아직 기본 비밀번호를 쓰면 자동 로그인하고 변경을 권한다(PBKDF2 확인은 EDT 밖에서).
        Optional<UserSession> startSession;
        try {
            startSession = accountService.defaultAdminSession();
        } catch (RuntimeException e) {
            log.warn("기본 관리자 자동 로그인 여부를 확인하지 못했습니다");
            startSession = Optional.empty();
        }
        final Optional<UserSession> autoLogin = startSession;
        autoLogin.ifPresent(user -> log.info("기본 시스템 관리자로 자동 로그인합니다(비밀번호 변경 권장)"));
        var appearance = new ThemeService(tx, new JpaThemePreferenceRepository(tx),
                id -> accounts.findActiveRole(id).isPresent(), Clock.systemUTC(), forcedTheme());
        var osThemeDetector = new WindowsMacOsThemeDetector();
        var initialOwner = autoLogin.map(UserSession::userId);
        var mode = initialMode(appearance, initialOwner);
        var osTheme = mode == ThemeMode.SYSTEM ? osThemeDetector.detect() : ResolvedTheme.LIGHT;
        var initialTheme = AppTheme.of(mode.resolve(osTheme), typography);
        log.info("테마: 모드={}, 적용={}", mode, initialTheme.mode());
        var reviewService = new ReviewService(validatorFactory.getValidator(), tx, new JpaReviewRepository(tx),
                Clock.systemUTC());
        Clock catalogClock = Clock.system(ZoneId.of("Asia/Seoul"));
        var detailService = new StoreDetailService(tx, new JpaStoreDetailRepository(tx));
        var browser = new DesktopBrowserOpener();
        var mapSettings = KakaoMapSettings.load(System::getenv, key -> readLocalSetting(tx, key));
        var mapServer = new LoopbackMapHttpServer(mapSettings.jsKey());
        var images = buildImageService(paths, tx);
        var publicDataHttp = new OkHttpClient.Builder().callTimeout(Duration.ofSeconds(25))
                .connectTimeout(Duration.ofSeconds(5)).readTimeout(Duration.ofSeconds(15)).build();
        List<PublicDataProvider> providers = publicDataProviders(new DatagoTransport(publicDataHttp));
        var syncProgress = new EdtStateStore<>(SyncBoard.initial(providers.stream().map(PublicDataProvider::source).toList()));
        var credentials = new ApiCredentialResolver(System::getenv, key -> readLocalSetting(tx, key));
        var sync = new PublicDataSyncService(providers,
                source -> credentials.resolve(source).value().orElse(null), adminAccess, tx,
                new CatalogImportService(tx, new JpaStoreCatalogRepository(tx), Clock.systemUTC()),
                new JpaSyncRunRepository(tx), executors.http(), executors.dbWrite(), Clock.systemUTC(),
                update -> SwingUtilities.invokeLater(() -> syncProgress.update(board -> board.with(update))));
        try {
            sync.recoverInterruptedRuns();
        } catch (RuntimeException e) {
            log.warn("종료되지 않은 동기화 기록을 정리하지 못했습니다");
        }
        var mergeReview = new SourceMergeReviewService(tx, adminAccess, new JpaStoreCatalogRepository(tx),
                SourcePayloadDecoder.of(providers), new DefaultSourcePriority(), Clock.systemUTC());
        var storeMerge = new StoreMergeService(tx, adminAccess, new JpaStoreCatalogRepository(tx),
                SourcePayloadDecoder.of(providers), new DefaultSourcePriority(), Clock.systemUTC());
        var adminStoreRepository = new JpaAdminStoreRepository(tx);
        var adminStores = new AdminStoreService(tx, adminAccess, adminStoreRepository, new JpaStoreCatalogRepository(tx),
                SourcePayloadDecoder.of(providers), new DefaultSourcePriority(), Clock.systemUTC());

        SwingUtilities.invokeLater(() -> {
            AppThemeDefaults.install(initialTheme);
            var activeTheme = new AtomicReference<>(initialTheme);
            var themeController = new ThemeController(appearance, osThemeDetector,
                    new EdtStateStore<>(new ThemeController.State(mode, osTheme, false, false, "")), initialOwner,
                    executors.dbRead(), executors.dbWrite(), executors.system());
            var mapPanel = new KakaoMapPanel(initialTheme, mapServer, mapSettings.port(), executors.http(),
                    browser::open, RsisApplication::copyToClipboard);
            // 탐색 흐름 상태는 앱 실행 동안 유지한다(상세 → 뒤로 가기에서 재조회하지 않음).
            var exploreStore = new EdtStateStore<>(ExploreState.INITIAL);
            var exploreController = new ExploreController(exploreStore, searchService::search,
                    executors.dbRead(), SwingUtilities::invokeLater, StoreSearchService.DEFAULT_PAGE_SIZE);
            AtomicReference<NavigationRouter> routerRef = new AtomicReference<>();
            var session = new EdtStateStore<Optional<UserSession>>(autoLogin);
            var defaultAdminNotice = new EdtStateStore<>(autoLogin.isPresent());
            var bookmarks = new BookmarkController(session, new EdtStateStore<>(BookmarkController.State.GUEST),
                    bookmarkService, executors.dbRead(), executors.dbWrite());
            Runnable openLogin = () -> routerRef.get().navigate(new ScreenRoute.Login());
            var reviewComposer = new ReviewComposer(session, reviewService, executors.dbWrite(), openLogin);
            Supplier<ScreenLifecycle> explore = () -> new ExploreScreen(activeTheme.get(), exploreStore, exploreController,
                    route -> routerRef.get().navigate(route),
                    store -> store.coordinates().ifPresent(p -> browser.open(KakaoMapLinks.place(store.name(), p))),
                    mapPanel, images);
            var recommendStore = new EdtStateStore<>(RecommendState.initial(LocalDate.now(catalogClock)));
            var recommendController = new RecommendController(recommendStore, recommendService::recommend,
                    executors.dbRead(), SwingUtilities::invokeLater, catalogClock);
            var catalogSubscription = syncProgress.subscribe(SyncBoard::last, last -> last.ifPresent(update -> {
                if (update.phase() == PublicDataSyncService.Phase.SUCCESS
                        && (update.counts().inserted() > 0 || update.counts().updated() > 0 || update.counts().linked() > 0)) {
                    exploreController.catalogChanged();
                    recommendController.catalogChanged();
                }
            }));
            Supplier<ScreenLifecycle> recommend = () -> new RecommendScreen(activeTheme.get(), recommendStore, recommendController,
                    mapPanel, bookmarks, route -> routerRef.get().navigate(route));
            var detailStore = new EdtStateStore<>(StoreDetailState.INITIAL);
            var detailController = new StoreDetailController(detailStore, detailService::load, detailService::reviews,
                    executors.dbRead(), SwingUtilities::invokeLater);
            Supplier<ScreenLifecycle> detail = () -> new StoreDetailScreen(activeTheme.get(), detailStore, detailController,
                    () -> {
                        if (!routerRef.get().back()) {
                            boolean fromRecommend = routerRef.get().currentRoute().orElse(null)
                                    instanceof ScreenRoute.StoreDetail route && route.fromRecommend();
                            routerRef.get().navigateRoot(fromRecommend ? new ScreenRoute.Recommend() : new ScreenRoute.Explore());
                        }
                    },
                    () -> exploreStore.current().retainedSearchLabel(),
                    mapPanel, images, bookmarks, openLogin, reviewComposer::open);
            var apiSettingsController = new AdminApiSettingsController(
                    new EdtStateStore<>(AdminApiSettingsController.State.HIDDEN), apiSettings,
                    executors.dbRead(), executors.dbWrite());
            Supplier<ScreenLifecycle> settings = () -> new SettingsScreen(activeTheme.get(),
                    () -> routerRef.get().navigate(new ScreenRoute.Licenses()), session, apiSettingsController, themeController);
            var historyController = new SyncHistoryController(new EdtStateStore<>(SyncHistoryController.State.INITIAL),
                    sync, executors.dbRead());
            var mergeController = new MergeReviewController(new EdtStateStore<>(MergeReviewController.State.INITIAL),
                    mergeReview, session::current, executors.dbRead(), executors.dbWrite(), SwingUtilities::invokeLater,
                    () -> {
                        exploreController.catalogChanged();
                        recommendController.catalogChanged();
                    });
            Supplier<ScreenLifecycle> dataSync = () -> new DataSyncScreen(activeTheme.get(), session, syncProgress, sync,
                    historyController, mergeController, () -> routerRef.get().navigate(new ScreenRoute.Settings()));
            Supplier<ScreenLifecycle> licenses = () -> new LicensesScreen(activeTheme.get(), appVersion, packagedNotices, () -> {
                if (!routerRef.get().back()) {
                    routerRef.get().navigateRoot(new ScreenRoute.Settings());
                }
            });
            var loginState = new EdtStateStore<>(LoginController.Status.IDLE);
            Runnable returnFromLogin = () -> {
                if (!routerRef.get().back()) {
                    routerRef.get().navigateRoot(new ScreenRoute.Explore());
                }
            };
            var loginController = new LoginController(loginState, session, auth, executors.dbRead(), returnFromLogin);
            Supplier<ScreenLifecycle> login = () -> new LoginScreen(activeTheme.get(), loginState, loginController,
                    returnFromLogin, () -> routerRef.get().navigate(new ScreenRoute.SignUp()));
            var signUpState = new EdtStateStore<>(SignUpController.State.IDLE);
            Runnable returnToLogin = () -> {
                if (!routerRef.get().back()) {
                    routerRef.get().navigateRoot(new ScreenRoute.Login());
                }
            };
            Runnable exitSignUp = () -> {
                returnToLogin.run();
                returnFromLogin.run();
            };
            var signUpController = new SignUpController(signUpState, registration, executors.dbWrite(), user -> {
                session.update(ignored -> Optional.of(user));
                exitSignUp.run();
            });
            Supplier<ScreenLifecycle> signUp = () -> new SignUpScreen(activeTheme.get(), signUpState, signUpController,
                    returnToLogin, exitSignUp);
            var accountReviews = new AccountReviewController(new EdtStateStore<>(AccountReviewController.State.GUEST),
                    reviewService, executors.dbRead(), executors.dbWrite(), detailController::ownReviewChanged);
            var accountController = new AccountController(new EdtStateStore<>(AccountController.State.INITIAL), accountService,
                    session, defaultAdminNotice, executors.dbRead(), executors.dbWrite(), SwingUtilities::invokeLater);
            Supplier<ScreenLifecycle> account = () -> new AccountScreen(activeTheme.get(), session, openLogin, accountController,
                    accountReviews, reviewComposer, () -> routerRef.get().navigateRoot(new ScreenRoute.Explore()));
            var adminStoresController = new AdminStoresController(new EdtStateStore<>(AdminStoresController.State.INITIAL),
                    adminStores, storeMerge, session::current, executors.dbRead(), executors.dbWrite(), SwingUtilities::invokeLater,
                    () -> {
                        exploreController.catalogChanged();
                        recommendController.catalogChanged();
                    });
            Supplier<ScreenLifecycle> adminStoresScreen = () -> new AdminStoresScreen(activeTheme.get(), adminStoresController, session,
                    route -> routerRef.get().navigate(route));
            var adminStoreDetail = new AdminStoreDetailService(tx, adminStores, adminStoreRepository,
                    new JpaStoreDetailRepository(tx), Clock.systemUTC());
            var adminDetailController = new AdminStoreDetailController(new EdtStateStore<>(AdminStoreDetailController.State.INITIAL),
                    adminStoreDetail, session::current, executors.dbRead(), executors.dbWrite(), SwingUtilities::invokeLater,
                    () -> {
                        exploreController.catalogChanged();
                        recommendController.catalogChanged();
                    });
            Supplier<ScreenLifecycle> adminDetailScreen = () -> new AdminStoreDetailScreen(activeTheme.get(), adminDetailController, () -> {
                if (!routerRef.get().back()) {
                    routerRef.get().navigateRoot(new ScreenRoute.AdminStores(null));
                }
            });
            var memberAdminController = new MemberAdminController(new EdtStateStore<>(MemberAdminController.State.INITIAL),
                    memberAdmin, session, executors.dbRead(), executors.dbWrite());
            Supplier<ScreenLifecycle> members = () -> new MemberAdminScreen(activeTheme.get(), memberAdminController);
            CardLayoutRouter router = buildRouter(activeTheme::get, explore, recommend, detail, settings, licenses, login, signUp,
                    account, dataSync, adminStoresScreen, adminDetailScreen, members,
                    route -> NavSection.allows(route, session.current()));
            routerRef.set(router);
            MainFrame frame = new MainFrame(initialTheme, router, () -> {
                // 종료 단계는 rsis-shutdown 스레드에서 실행한다. EDT에서 대기하지 않는다.
                shutdown.startAsync(() -> SwingUtilities.invokeLater(() -> {
                    log.info("RSIS 종료");
                    System.exit(0);
                }));
            });
            var sidebarSession = session.subscribe(value -> value, user -> {
                frame.sidebar().showSession(user);
                router.recheckAccess(new ScreenRoute.Explore());
            });
            frame.setTopBanner(new DefaultAdminBanner(initialTheme, () -> router.navigate(new ScreenRoute.Account())));
            var themeSession = session.subscribe(user -> user.map(UserSession::userId), themeController::showOwner);
            var themeSubscription = themeController.onResolvedTheme(resolved -> {
                if (activeTheme.get().mode() != resolved) {
                    var next = AppTheme.of(resolved, typography);
                    activeTheme.set(next);
                    frame.applyTheme(next);
                    mapPanel.applyTheme(next);
                }
            });
            // 자동 로그인한 그 관리자 세션이 유지되고 비밀번호를 아직 바꾸지 않은 동안만 안내 배너를 보인다.
            Runnable bannerUpdate = () -> frame.setTopBannerVisible(defaultAdminNotice.current() && autoLogin.isPresent()
                    && session.current().map(UserSession::userId).equals(autoLogin.map(UserSession::userId)));
            var bannerSession = session.subscribe(value -> value, user -> bannerUpdate.run());
            var bannerNotice = defaultAdminNotice.subscribe(value -> value, value -> bannerUpdate.run());

            shutdown.register("신규 작업 차단", () -> {
                        images.stopAccepting();
                        sync.stopAccepting();
                    })
                    .register("화면 정리", () -> SwingUtilities.invokeAndWait(() -> {
                        frame.setVisible(false);
                        sidebarSession.close();
                        bannerSession.close();
                        bannerNotice.close();
                        catalogSubscription.close();
                        themeSubscription.close();
                        themeSession.close();
                        themeController.close();
                        frame.disposeScreens();
                        frame.dispose();
                    }))
                    .register("동기화 종료", () -> sync.awaitIdle(5))
                    .register("지도 WebView 정리", mapPanel::awaitWebViewCleanup)
                    .register("지도 루프백 서버 종료", mapServer::close)
                    .register("JavaFX 종료", mapPanel::exitJavaFx)
                    .register("이미지 작업 및 캐시 종료", images::close)
                    .register("실행기 종료", () -> executors.awaitShutdown(5, TimeUnit.SECONDS))
                    .register("공공데이터 HTTP 정리", () -> publicDataHttp.connectionPool().evictAll())
                    .register("검증기 종료", validatorFactory::close)
                    .register("DB 종료", emf::close)
                    .register("실행 잠금 해제", instanceLock::close);
            shutdown.installShutdownHook(() -> {
                try {
                    validatorFactory.close();
                } finally {
                    emf.close();
                }
            });

            frame.router().navigateRoot(new ScreenRoute.Explore());
            frame.setVisible(true);
            log.info("메인 창 표시");
        });
    }

    /**
     * 공공데이터 출처 등록. 새 출처는 파서와 함께 여기에만 추가하고, 동기화 서비스·화면은 바꾸지 않는다.
     * 모범음식점은 원본에 같은 가게가 반복되므로 같은 키를 건너뛴다.
     */
    static List<PublicDataProvider> publicDataProviders(DatagoTransport transport) {
        return List.of(
                new DatagoProvider(PublicDataSource.BUSAN_FOOD, QuerySpec.DATAGO,
                        new PublicDataProvider.PagingPolicy(100, 10_000, false), new BusanFoodResponseParser(), transport),
                new DatagoProvider(PublicDataSource.BUSAN_EXEMPLARY, QuerySpec.DATAGO,
                        new PublicDataProvider.PagingPolicy(100, 10_000, true), new BusanExemplaryResponseParser(), transport),
                new DatagoProvider(PublicDataSource.BUSAN_KIDS_CARD, QuerySpec.ODCLOUD,
                        new PublicDataProvider.PagingPolicy(1000, 50_000, true), new BusanKidsCardResponseParser(), transport));
    }

    private static String readLocalSetting(JpaTransactionRunner tx, String key) {
        return tx.readOnly(() -> {
            var property = tx.currentEntityManager().find(SysPropEntity.class, key);
            return property == null ? null : property.getPropValue();
        });
    }

    private static DefaultImageService buildImageService(AppPaths paths, JpaTransactionRunner tx) {
        var http = new OkHttpClient.Builder()
                .callTimeout(Duration.ofSeconds(8))
                .connectTimeout(Duration.ofSeconds(3))
                .readTimeout(Duration.ofSeconds(5));
        try {
            var directory = Files.createDirectories(paths.imageCacheDir());
            http.cache(new Cache(directory.toFile(), imageDiskCacheBytes(tx)));
        } catch (IOException | SecurityException e) {
            log.warn("이미지 디스크 캐시 폴더를 열 수 없어 메모리 캐시를 사용합니다");
        }
        return new DefaultImageService(http.build(), SwingUtilities::invokeLater, 48L * 1024 * 1024);
    }

    private static long imageDiskCacheBytes(JpaTransactionRunner tx) {
        long sizeMb = 200;
        try {
            String configured = System.getenv("RSIS_IMAGE_CACHE_MAX_MB");
            if (configured == null || configured.isBlank()) {
                configured = readLocalSetting(tx, "system.cache.image.max_mb");
            }
            if (configured != null) {
                int value = Integer.parseInt(configured.strip());
                if (value > 0) {
                    sizeMb = value;
                }
            }
        } catch (RuntimeException e) {
            log.warn("이미지 캐시 용량 설정을 읽지 못해 기본값을 사용합니다");
        }
        return sizeMb * 1024 * 1024;
    }

    private static void copyToClipboard(String text) {
        try {
            java.awt.Toolkit.getDefaultToolkit().getSystemClipboard()
                    .setContents(new java.awt.datatransfer.StringSelection(text), null);
        } catch (IllegalStateException e) {
            log.warn("클립보드를 사용할 수 없어 복사하지 못했습니다");
        }
    }

    private static CardLayoutRouter buildRouter(Supplier<AppTheme> theme, Supplier<ScreenLifecycle> explore,
                                                Supplier<ScreenLifecycle> recommend, Supplier<ScreenLifecycle> detail,
                                                Supplier<ScreenLifecycle> settings,
                                                Supplier<ScreenLifecycle> licenses, Supplier<ScreenLifecycle> login,
                                                Supplier<ScreenLifecycle> signUp, Supplier<ScreenLifecycle> account,
                                                Supplier<ScreenLifecycle> dataSync,
                                                Supplier<ScreenLifecycle> adminStores,
                                                Supplier<ScreenLifecycle> adminDetail,
                                                Supplier<ScreenLifecycle> members,
                                                Predicate<ScreenRoute> access) {
        CardLayoutRouter.Builder builder = CardLayoutRouter.builder().access(access);
        for (NavSection section : NavSection.values()) {
            builder.screen(section.root().getClass(), () -> new PlaceholderScreen(section.label(), theme.get()));
        }
        builder.screen(ScreenRoute.Explore.class, explore);
        return builder
                .screen(ScreenRoute.Recommend.class, recommend)
                .screen(ScreenRoute.StoreDetail.class, detail)
                .screen(ScreenRoute.Settings.class, settings)
                .screen(ScreenRoute.Login.class, login)
                .screen(ScreenRoute.Account.class, account)
                .screen(ScreenRoute.DataSync.class, dataSync)
                .screen(ScreenRoute.AdminStores.class, adminStores)
                .screen(ScreenRoute.SignUp.class, signUp)
                .screen(ScreenRoute.AdminStoreDetail.class, adminDetail)
                .screen(ScreenRoute.AdminUsers.class, members)
                .screen(ScreenRoute.Licenses.class, licenses)
                .build();
    }

    private static Optional<ThemeMode> forcedTheme() {
        String configured = System.getenv("RSIS_THEME");
        if (configured == null || configured.isBlank()) {
            configured = System.getProperty(THEME_PROPERTY);
        }
        return Optional.ofNullable(configured).filter(value -> !value.isBlank()).map(ThemeMode::parse);
    }

    private static ThemeMode initialMode(ThemeService preferences, Optional<Long> owner) {
        try {
            return preferences.load(owner);
        } catch (RuntimeException e) {
            log.warn("테마 설정을 읽지 못해 시스템 설정을 사용합니다");
            return ThemeMode.SYSTEM;
        }
    }

    private static void showStartupDiagnosticAndExit(StartupDiagnostic diagnostic) {
        if (diagnostic.exitCode() != 0) {
            log.error("부팅 진단\n{}", diagnostic.copyText());
        }
        try {
            if (!GraphicsEnvironment.isHeadless()) {
                var mode = forcedTheme().orElse(ThemeMode.SYSTEM);
                var resolved = mode.resolve(mode == ThemeMode.SYSTEM
                        ? new WindowsMacOsThemeDetector().detect() : ResolvedTheme.LIGHT);
                var theme = AppTheme.of(resolved, AppTypography.from(AppFonts.load()));
                SwingUtilities.invokeAndWait(() -> {
                    AppThemeDefaults.install(theme);
                    StartupDiagnosticDialog.show(diagnostic, theme);
                });
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (Exception e) {
            log.error("부팅 진단 화면 표시 실패 ({})", e.getClass().getSimpleName());
        } finally {
            if (instanceLock != null) {
                try {
                    instanceLock.close();
                } catch (IOException e) {
                    log.warn("종료 중 실행 잠금을 닫지 못했습니다");
                }
            }
        }
        System.exit(diagnostic.exitCode());
    }
}
