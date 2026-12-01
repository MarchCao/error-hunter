package top.haice.errorhunter

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddCircle
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import top.haice.errorhunter.feature.batch.BatchDetailScreen
import top.haice.errorhunter.feature.batch.BatchListScreen
import top.haice.errorhunter.feature.capture.CaptureScreen
import top.haice.errorhunter.feature.confirm.ConfirmScreen
import top.haice.errorhunter.feature.home.ParentHomeScreen
import top.haice.errorhunter.feature.home.StudentHomeScreen
import top.haice.errorhunter.feature.library.LibraryScreen
import top.haice.errorhunter.feature.library.QuestionDetailScreen
import top.haice.errorhunter.feature.onboarding.OnboardingScreen
import top.haice.errorhunter.feature.pdf.PdfScreen
import top.haice.errorhunter.feature.review.ReviewHubScreen
import top.haice.errorhunter.feature.review.ReviewScreen
import top.haice.errorhunter.feature.settings.SettingsScreen
import top.haice.errorhunter.feature.textbook.TextbookDetailScreen
import top.haice.errorhunter.feature.textbook.TextbookListScreen
import top.haice.errorhunter.feature.textbook.TextbookReaderScreen
import top.haice.errorhunter.ui.LocalContainer
import top.haice.errorhunter.ui.PinDialog
import top.haice.errorhunter.ui.Routes
import top.haice.errorhunter.ui.theme.ErrorHunterTheme

/** V0.2 底部导航（家长模式一级页面）：首页、错题本、拍照、复习、我的。 */
private data class BottomTab(val route: String, val label: String, val icon: ImageVector)

private val BottomTabs = listOf(
    BottomTab(Routes.PARENT_HOME, "首页", Icons.Filled.Home),
    BottomTab(Routes.LIBRARY, "错题本", Icons.Filled.List),
    BottomTab(Routes.CAPTURE, "拍照", Icons.Filled.AddCircle),
    BottomTab(Routes.REVIEW_HOME, "复习", Icons.Filled.Refresh),
    BottomTab(Routes.SETTINGS, "我的", Icons.Filled.Person),
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val container = (application as ErrorHunterApp).container
        setContent {
            ErrorHunterTheme {
                CompositionLocalProvider(LocalContainer provides container) {
                    var boot by remember { mutableStateOf<Boot>(Boot.Loading) }
                    // V0.2：PIN 默认关闭（可选儿童保护）。未开启时家长功能直接可用，不弹验证。
                    var parentUnlocked by remember { mutableStateOf(!container.pinStore.isPinRequired()) }
                    var studentMode by remember { mutableStateOf(false) }
                    var showPinDialog by remember { mutableStateOf(false) }

                    androidx.compose.runtime.LaunchedEffect(Unit) {
                        container.repository.resetStaleAnalyzing()
                        val child = container.repository.getFirstChild()
                        boot = if (child == null) Boot.NeedsOnboarding else Boot.Ready
                    }

                    when (val b = boot) {
                        is Boot.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator()
                        }
                        else -> {
                            val navController = rememberNavController()
                            // 退出学生模式的唯一状态转换（小g Review 7271709502，第 3 项）：
                            // 有 PIN 与无 PIN 走同一条路——清学生模式、解锁家长、
                            // 回家长首页并清掉学生页栈。两条退出路径都调它，不各自拼。
                            val exitStudentMode: () -> Unit = {
                                studentMode = false
                                parentUnlocked = true
                                navController.navigate(Routes.PARENT_HOME) {
                                    popUpTo(Routes.STUDENT_HOME) { inclusive = true }
                                }
                            }
                            val start = if (b is Boot.NeedsOnboarding) Routes.ONBOARDING else Routes.PARENT_HOME
                            Scaffold(
                                bottomBar = {
                                    val backStackEntry by navController.currentBackStackEntryAsState()
                                    val destination = backStackEntry?.destination
                                    // 只在一级页面显示底部导航；学生模式与详情/流程页不显示。
                                    val showBar = !studentMode && destination?.hierarchy?.any { dest ->
                                        BottomTabs.any { it.route == dest.route }
                                    } == true
                                    if (showBar) {
                                        EhBottomBar(navController = navController)
                                    }
                                },
                            ) { innerPadding ->
                                // 进程重启后 parentUnlocked=false：家长页入口须先过 PIN（PinDialog 在 ParentHome 内触发）
                                NavHost(
                                    navController = navController,
                                    startDestination = start,
                                    modifier = Modifier.padding(innerPadding),
                                ) {
                                    composable(Routes.ONBOARDING) {
                                        OnboardingScreen(onDone = {
                                            boot = Boot.Ready
                                            navController.navigate(Routes.PARENT_HOME) {
                                                popUpTo(Routes.ONBOARDING) { inclusive = true }
                                            }
                                        })
                                    }
                                    composable(Routes.PARENT_HOME) {
                                        ParentHomeScreen(
                                            navController = navController,
                                            parentUnlocked = parentUnlocked,
                                            onRequestUnlock = {
                                                // V0.2：PIN 未开启时直接解锁，不弹框阻碍使用。
                                                if (container.pinStore.isPinRequired()) showPinDialog = true
                                                else parentUnlocked = true
                                            },
                                            onEnterStudentMode = { studentMode = true; navController.navigate(Routes.STUDENT_HOME) },
                                        )
                                    }
                                    composable(Routes.CAPTURE) { CaptureScreen(navController = navController) }
                                    composable(Routes.CONFIRM) { backStack ->
                                        ConfirmScreen(
                                            navController = navController,
                                            questionId = backStack.arguments?.getString("questionId").orEmpty(),
                                        )
                                    }
                                    composable(Routes.LIBRARY) { LibraryScreen(navController = navController) }
                                    composable(Routes.DETAIL) { backStack ->
                                        QuestionDetailScreen(
                                            navController = navController,
                                            questionId = backStack.arguments?.getString("questionId").orEmpty(),
                                        )
                                    }
                                    composable(Routes.REVIEW_HOME) { ReviewHubScreen(navController = navController) }
                                    composable(Routes.STUDENT_HOME) {
                                        StudentHomeScreen(
                                            navController = navController,
                                            onExitStudentMode = {
                                                if (container.pinStore.isPinRequired()) showPinDialog = true
                                                else exitStudentMode()
                                            },
                                        )
                                    }
                                    composable(Routes.REVIEW) { backStack ->
                                        ReviewScreen(
                                            navController = navController,
                                            questionId = backStack.arguments?.getString("questionId").orEmpty(),
                                        )
                                    }
                                    composable(Routes.PDF) { PdfScreen(navController = navController) }
                                    composable(Routes.BATCHES) { BatchListScreen(navController = navController) }
                                    composable(Routes.BATCH_DETAIL) { backStack ->
                                        BatchDetailScreen(
                                            navController = navController,
                                            batchId = backStack.arguments?.getString("batchId").orEmpty(),
                                        )
                                    }
                                    composable(Routes.SETTINGS) { SettingsScreen(navController = navController) }
                                    composable(Routes.TEXTBOOKS) { TextbookListScreen(navController = navController) }
                                    composable(Routes.TEXTBOOK_DETAIL) { backStack ->
                                        TextbookDetailScreen(
                                            navController = navController,
                                            textbookId = backStack.arguments?.getString("textbookId").orEmpty(),
                                        )
                                    }
                                    composable(
                                        route = Routes.TEXTBOOK_READER + "?page={page}",
                                        arguments = listOf(
                                            androidx.navigation.navArgument("page") {
                                                type = androidx.navigation.NavType.IntType
                                                defaultValue = -1
                                            },
                                        ),
                                    ) { backStack ->
                                        val pageArg = backStack.arguments?.getInt("page") ?: -1
                                        TextbookReaderScreen(
                                            navController = navController,
                                            textbookId = backStack.arguments?.getString("textbookId").orEmpty(),
                                            initialPage = if (pageArg > 0) pageArg else null,
                                        )
                                    }
                                }
                            }
                            if (showPinDialog) {
                                PinDialog(
                                    title = "家长验证",
                                    onDismiss = { showPinDialog = false },
                                    onUnlocked = {
                                        showPinDialog = false
                                        parentUnlocked = true
                                        if (studentMode) exitStudentMode()
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    private sealed interface Boot {
        data object Loading : Boot
        data object NeedsOnboarding : Boot
        data object Ready : Boot
    }
}

@Composable
private fun EhBottomBar(navController: NavHostController) {
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = backStackEntry?.destination
    NavigationBar {
        BottomTabs.forEach { tab ->
            val selected = currentDestination?.hierarchy?.any { it.route == tab.route } == true
            NavigationBarItem(
                selected = selected,
                onClick = {
                    navController.navigate(tab.route) {
                        popUpTo(navController.graph.findStartDestination().id) {
                            saveState = true
                        }
                        launchSingleTop = true
                        restoreState = true
                    }
                },
                icon = { Icon(tab.icon, contentDescription = tab.label) },
                label = { Text(tab.label) },
            )
        }
    }
}
