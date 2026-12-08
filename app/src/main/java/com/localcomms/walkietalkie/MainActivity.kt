package com.localcomms.walkietalkie

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.localcomms.walkietalkie.ui.WalkieTalkieViewModel
import com.localcomms.walkietalkie.ui.screens.DashboardScreen
import com.localcomms.walkietalkie.ui.screens.NetworkConfigScreen
import com.localcomms.walkietalkie.ui.theme.LocalCommsTheme

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            LocalCommsTheme {
                val viewModel: WalkieTalkieViewModel = viewModel()
                val radioState by viewModel.uiState.collectAsStateWithLifecycle()
                val savedSettings by viewModel.savedSettings.collectAsStateWithLifecycle()
                val navController = rememberNavController()

                NavHost(
                    navController = navController,
                    startDestination = ROUTE_DASHBOARD
                ) {
                    composable(ROUTE_DASHBOARD) {
                        DashboardScreen(
                            state = radioState,
                            onToggleRadio = viewModel::toggleRadioPower,
                            onStartPtt = viewModel::startPushToTalk,
                            onStopPtt = viewModel::stopPushToTalk,
                            onOpenNetworkSetup = {
                                viewModel.refreshLocalIp()
                                navController.navigate(ROUTE_NETWORK_CONFIG)
                            },
                            onDismissError = viewModel::clearError,
                            onDismissRoomFull = viewModel::clearRoomFullAlert
                        )
                    }

                    composable(ROUTE_NETWORK_CONFIG) {
                        NetworkConfigScreen(
                            state = radioState,
                            savedSettings = savedSettings,
                            onBack = { navController.popBackStack() },
                            onRefreshIp = viewModel::refreshLocalIp,
                            onStartHosting = viewModel::startHosting,
                            onStopSession = viewModel::stopSession,
                            onSaveAndConnect = viewModel::saveAndConnectClient,
                            onKickClient = viewModel::kickClient,
                            onDismissRoomFull = viewModel::clearRoomFullAlert
                        )
                    }
                }
            }
        }
    }

    companion object {
        private const val ROUTE_DASHBOARD = "dashboard"
        private const val ROUTE_NETWORK_CONFIG = "network_config"
    }
}
