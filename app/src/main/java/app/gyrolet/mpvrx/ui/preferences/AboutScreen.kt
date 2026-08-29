/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package app.gyrolet.mpvrx.ui.preferences

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.widget.ImageView
import android.widget.Toast
import androidx.annotation.StringRes
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import app.gyrolet.mpvrx.ui.components.IconSwitch
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.net.toUri
import androidx.lifecycle.viewmodel.compose.viewModel
import app.gyrolet.mpvrx.BuildConfig
import app.gyrolet.mpvrx.R
import app.gyrolet.mpvrx.presentation.Screen
import app.gyrolet.mpvrx.presentation.crash.CrashActivity.Companion.collectDeviceInfo
import app.gyrolet.mpvrx.ui.icons.Icon
import app.gyrolet.mpvrx.ui.icons.Icons
import app.gyrolet.mpvrx.ui.utils.LocalBackStack
import app.gyrolet.mpvrx.ui.utils.LocalShowSettingsBackArrow
import app.gyrolet.mpvrx.ui.utils.popSafely
import app.gyrolet.mpvrx.utils.clipboard.SafeClipboard
import app.gyrolet.mpvrx.utils.update.UpdateViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.serialization.Serializable

@Serializable
object AboutScreen : Screen {
  @Suppress("DEPRECATION")
  @OptIn(ExperimentalMaterial3Api::class)
  @Composable
  override fun Content() {
    val context = LocalContext.current
    val backstack = LocalBackStack.current
    val packageManager: PackageManager = context.packageManager
    val packageInfo = packageManager.getPackageInfo(context.packageName, 0)
    val versionName =
      packageInfo.versionName?.substringBefore('-') ?: packageInfo.versionName ?: BuildConfig.VERSION_NAME
    val buildType = BuildConfig.BUILD_TYPE
    val githubRepoUrl = stringResource(R.string.github_repo_url)
    val settingsScrollState = rememberScrollState()
    val settingsHighlight =
      rememberSettingsSearchHighlight(AboutScreen, settingsScrollState, MaterialTheme.colorScheme.primary)

    // Conditionally initialize update feature based on build config
    val updateViewModel: UpdateViewModel? =
      if (BuildConfig.ENABLE_UPDATE_FEATURE) {
        viewModel(context as androidx.activity.ComponentActivity)
      } else {
        null
      }
    val updateState by (
      updateViewModel?.updateState ?: MutableStateFlow(
        UpdateViewModel.UpdateState.Idle,
      )
    ).collectAsState()

    // Show toast when no update is available after manual check (only if update feature is enabled)
    LaunchedEffect(updateState) {
      if (BuildConfig.ENABLE_UPDATE_FEATURE &&
        updateViewModel != null &&
        updateState is UpdateViewModel.UpdateState.NoUpdate
      ) {
        Toast
          .makeText(
            context,
            context.getString(app.gyrolet.mpvrx.R.string.ui_already_using_latest_version),
            Toast.LENGTH_SHORT,
          ).show()
        updateViewModel.dismissNoUpdate()
      }
    }

    Scaffold(
      topBar = {
        TopAppBar(
          title = {
            Text(
              modifier = Modifier.settingsSearchTarget(R.string.pref_about_title),
              text = stringResource(id = R.string.pref_about_title),
              style = MaterialTheme.typography.headlineSmall,
              fontWeight = FontWeight.ExtraBold,
              color = MaterialTheme.colorScheme.primary,
            )
          },
          navigationIcon = {
            if (LocalShowSettingsBackArrow.current) {
              IconButton(onClick = { backstack.popSafely() }) {
                Icon(
                  imageVector = Icons.RoundedFilled.ArrowBack,
                  contentDescription = null,
                  tint = MaterialTheme.colorScheme.secondary,
                )
              }
            }
          },
        )
      },
    ) { paddingValues ->
      val cs = MaterialTheme.colorScheme
      val colorPrimary = cs.primaryContainer
      val colorTertiary = cs.tertiaryContainer
      val transition = rememberInfiniteTransition()
      val fraction by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec =
          infiniteRepeatable(
            animation = tween(durationMillis = 5000),
            repeatMode = RepeatMode.Reverse,
          ),
      )
      val cornerRadius = 28.dp

      Column(
        modifier =
          Modifier
            .padding(paddingValues)
            .then(settingsHighlight)
            .verticalScroll(settingsScrollState),
      ) {
        PreferenceCard {
          Box(
            modifier =
              Modifier
                .drawWithCache {
                  val cx = size.width - size.width * fraction
                  val cy = size.height * fraction

                  val gradient =
                    Brush.radialGradient(
                      colors = listOf(colorPrimary, colorTertiary),
                      center = Offset(cx, cy),
                      radius = 800f,
                    )

                  onDrawBehind {
                    drawRoundRect(
                      brush = gradient,
                      cornerRadius =
                        CornerRadius(
                          cornerRadius.toPx(),
                          cornerRadius.toPx(),
                        ),
                    )
                  }
                }.padding(16.dp),
          ) {
            Column {
              Row(verticalAlignment = Alignment.CenterVertically) {
                Box(modifier = Modifier.size(64.dp)) {
                  AndroidView(
                    modifier = Modifier.matchParentSize(),
                    factory = { ctx ->
                      ImageView(ctx).apply {
                        setImageResource(R.mipmap.ic_launcher)
                      }
                    },
                  )
                }

                Spacer(modifier = Modifier.width(16.dp))

                Column(modifier = Modifier.weight(1f)) {
                  Text(
                    text =
                      androidx.compose.ui.res
                        .stringResource(app.gyrolet.mpvrx.R.string.app_name),
                    style = MaterialTheme.typography.headlineMedium.copy(fontFamily = app.gyrolet.mpvrx.ui.theme.GoogleSansRounded),
                    fontWeight = FontWeight.Bold,
                    color = cs.onPrimaryContainer,
                  )
                  Spacer(Modifier.height(4.dp))
                  Text(
                    text = "v$versionName $buildType",
                    style = MaterialTheme.typography.bodyMedium,
                    color = cs.onPrimaryContainer.copy(alpha = 0.85f),
                  )
                  Spacer(Modifier.height(8.dp))
                  Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = cs.primary.copy(alpha = 0.16f),
                  ) {
                    Text(
                      text =
                        androidx.compose.ui.res
                          .stringResource(app.gyrolet.mpvrx.R.string.ui_by_ritesh_pandit),
                      modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                      style = MaterialTheme.typography.titleSmall,
                      fontWeight = FontWeight.SemiBold,
                      color = cs.onPrimaryContainer,
                    )
                  }
                }
              }

              Spacer(modifier = Modifier.height(20.dp))

              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
              ) {
                val btnContainer = cs.primary
                val btnContent = cs.onPrimary
                Button(
                  onClick = { backstack.add(LibrariesScreen) },
                  modifier =
                    Modifier
                      .weight(1f)
                      .height(56.dp),
                  shape = RoundedCornerShape(16.dp),
                  colors =
                    ButtonDefaults.buttonColors(
                      containerColor = btnContainer,
                      contentColor = btnContent,
                    ),
                ) {
                  Icon(
                    painter = painterResource(id = R.drawable.ic_library_cube),
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                  )
                  Spacer(modifier = Modifier.width(8.dp))
                  Text(
                    text = stringResource(id = R.string.pref_about_oss_libraries),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                  )
                }

                Button(
                  onClick = {
                    context.startActivity(
                      Intent(
                        Intent.ACTION_VIEW,
                        githubRepoUrl.toUri(),
                      ),
                    )
                  },
                  modifier =
                    Modifier
                      .weight(1f)
                      .height(56.dp),
                  shape = RoundedCornerShape(16.dp),
                  colors =
                    ButtonDefaults.buttonColors(
                      containerColor = btnContainer,
                      contentColor = btnContent,
                    ),
                ) {
                  Icon(
                    painter = painterResource(id = R.drawable.ic_github),
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                  )
                  Spacer(modifier = Modifier.width(8.dp))
                  Text(
                    text =
                      androidx.compose.ui.res
                        .stringResource(app.gyrolet.mpvrx.R.string.ui_github),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                  )
                }
              }

              Spacer(modifier = Modifier.height(20.dp))

              Column(
                modifier =
                  Modifier
                    .fillMaxWidth()
                    .clickable {
                      SafeClipboard.copyPlainText(context, "mpvrx_device_info", collectDeviceInfo())
                    },
              ) {
                Row(
                  verticalAlignment = Alignment.CenterVertically,
                  modifier = Modifier.padding(bottom = 8.dp),
                ) {
                  Icon(
                    imageVector = Icons.RoundedFilled.Info,
                    contentDescription =
                      androidx.compose.ui.res.stringResource(
                        app.gyrolet.mpvrx.R.string.ui_device_info,
                      ),
                    modifier = Modifier.size(20.dp),
                    tint = cs.onPrimaryContainer,
                  )
                  Spacer(modifier = Modifier.width(8.dp))
                  Text(
                    text =
                      androidx.compose.ui.res
                        .stringResource(app.gyrolet.mpvrx.R.string.ui_device_info),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = cs.onPrimaryContainer,
                  )
                }
                Text(
                  text = collectDeviceInfo(),
                  style = MaterialTheme.typography.bodySmall,
                  color = cs.onPrimaryContainer.copy(alpha = 0.85f),
                )
              }
            }
          }
        }

        Spacer(Modifier.height(8.dp))

        // Support / Donation Section
        PreferenceSectionHeader(title = stringResource(R.string.pref_section_support))
        PreferenceCard {
          Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
              Icon(
                imageVector = Icons.RoundedFilled.MonetizationOn,
                contentDescription = null,
                modifier = Modifier.size(24.dp),
                tint = cs.error,
              )
              Spacer(Modifier.width(10.dp))
              Text(
                text =
                  androidx.compose.ui.res
                    .stringResource(app.gyrolet.mpvrx.R.string.ui_buy_me_a_coffee),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = cs.onSurface,
              )
            }
            Spacer(Modifier.height(10.dp))
            Text(
              text =
                androidx.compose.ui.res.stringResource(
                  app.gyrolet.mpvrx.R.string.ui_if_you_enjoy_mpvrx_consider_supporting_its_development_every_bit,
                ),
              style = MaterialTheme.typography.bodyMedium,
              color = cs.onSurfaceVariant,
            )
            Spacer(Modifier.height(14.dp))
            Text(
              text = "Support options will be available in a future update.",
              style = MaterialTheme.typography.bodyMedium,
              color = cs.outline,
              fontWeight = FontWeight.Medium
            )
          }
        }

        Spacer(Modifier.height(8.dp))

        // Updates Section (only show if update feature is enabled)
        if (BuildConfig.ENABLE_UPDATE_FEATURE && updateViewModel != null) {
          PreferenceSectionHeader(title = stringResource(R.string.pref_section_updates))
          PreferenceCard {
            val isAutoUpdateEnabled by updateViewModel.isAutoUpdateEnabled.collectAsState()
            Column {
              Row(
                modifier =
                  Modifier
                    .fillMaxWidth()
                    .clickable { updateViewModel.toggleAutoUpdate(!isAutoUpdateEnabled) }
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
              ) {
                Column(
                  modifier = Modifier.weight(1f),
                ) {
                  Text(
                    text =
                      androidx.compose.ui.res.stringResource(
                        app.gyrolet.mpvrx.R.string.ui_auto_check_for_updates,
                      ),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = cs.onSurface,
                  )
                  Spacer(modifier = Modifier.height(2.dp))
                  Text(
                    text =
                      androidx.compose.ui.res.stringResource(
                        app.gyrolet.mpvrx.R.string.ui_check_on_startup,
                      ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = cs.outline,
                  )
                }
                IconSwitch(
                  checked = isAutoUpdateEnabled,
                  onCheckedChange = { updateViewModel.toggleAutoUpdate(it) },
                )
              }

              PreferenceDivider()

              Column(modifier = Modifier.padding(16.dp)) {
                Button(
                  onClick = { updateViewModel.checkForUpdate(manual = true) },
                  modifier = Modifier.fillMaxWidth().height(50.dp),
                  shape = RoundedCornerShape(12.dp),
                  colors =
                    ButtonDefaults.buttonColors(
                      containerColor = cs.secondaryContainer,
                      contentColor = cs.onSecondaryContainer,
                    ),
                  elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp),
                ) {
                  Icon(Icons.RoundedFilled.Update, null, modifier = Modifier.size(18.dp))
                  Spacer(Modifier.width(8.dp))
                  Text(
                    androidx.compose.ui.res.stringResource(
                      app.gyrolet.mpvrx.R.string.ui_check_for_updates_now,
                    ),
                    fontWeight = FontWeight.SemiBold,
                  )
                }
              }
            }
          }

          Spacer(Modifier.height(8.dp))
        }

        // System Stats Section
        PreferenceSectionHeader(title = stringResource(R.string.pref_section_system))

        val systemStats = remember { collectSystemStats(context) }
        PreferenceCard {
          systemStats.forEachIndexed { index, (label, value) ->
            SystemStatRow(label = label, value = value)
            if (index < systemStats.lastIndex) PreferenceDivider()
          }
        }

        Spacer(Modifier.height(12.dp))
      }
    }
  }
}

@Composable
private fun SystemStatRow(
  label: String,
  value: String,
) {
  Row(
    modifier =
      Modifier
        .fillMaxWidth()
        .padding(horizontal = 16.dp, vertical = 12.dp),
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Text(
      text = label,
      style = MaterialTheme.typography.bodyMedium,
      fontWeight = FontWeight.SemiBold,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
      modifier = Modifier.weight(1f).padding(end = 8.dp),
    )
    Text(
      text = value,
      style = MaterialTheme.typography.bodyMedium,
      fontWeight = FontWeight.Medium,
      color = MaterialTheme.colorScheme.onSurface,
      modifier = Modifier.weight(1.4f),
    )
  }
}

private fun collectSystemStats(context: Context): List<Pair<String, String>> {
  val pm = context.packageManager
  val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager

  // RAM
  val memInfo = ActivityManager.MemoryInfo()
  am.getMemoryInfo(memInfo)
  val totalRamMb = memInfo.totalMem / (1024 * 1024)
  val ramStr = if (totalRamMb >= 1024) "${"%.1f".format(totalRamMb / 1024f)} GB" else "$totalRamMb MB"

  // GLES version
  val configInfo = am.deviceConfigurationInfo
  val glesVersion =
    if (configInfo.reqGlEsVersion != android.content.pm.ConfigurationInfo.GL_ES_VERSION_UNDEFINED) {
      configInfo.glEsVersion
    } else {
      "Unknown"
    }

  // Vulkan
  val vulkanStr =
    when {
      pm.hasSystemFeature(PackageManager.FEATURE_VULKAN_HARDWARE_LEVEL, 1) -> {
        // Try to get Vulkan version from system features
        val features = pm.systemAvailableFeatures
        val vulkanVersionFeature =
          features.firstOrNull {
            it.name?.startsWith("android.hardware.vulkan.version") == true
          }
        if (vulkanVersionFeature != null && Build.VERSION.SDK_INT >= 26) {
          val ver = vulkanVersionFeature.version
          val major = (ver shr 22) and 0x3FF
          val minor = (ver shr 12) and 0x3FF
          "Vulkan $major.$minor (Level 1)"
        } else {
          "Vulkan 1.1+ (Level 1)"
        }
      }
      pm.hasSystemFeature(PackageManager.FEATURE_VULKAN_HARDWARE_LEVEL, 0) -> "Vulkan 1.0 (Level 0)"
      pm.hasSystemFeature("android.hardware.vulkan.compute") -> "Vulkan (compute)"
      else -> "Not supported"
    }

  // CPU ABIs
  val abis = Build.SUPPORTED_ABIS.take(2).joinToString(", ")

  // CPU cores
  val cores = Runtime.getRuntime().availableProcessors()

  return listOf(
    "Manufacturer" to Build.MANUFACTURER.replaceFirstChar { it.uppercase() },
    "Device" to "${Build.MODEL} (${Build.DEVICE})",
    "Android" to "${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
    "CPU ABI" to abis,
    "CPU Cores" to "$cores cores",
    "RAM" to ramStr,
    "OpenGL ES" to glesVersion,
    "mpv Renderer Build" to
      if (BuildConfig.MPV_SUPPORTS_VULKAN) {
        "OpenGL + Vulkan"
      } else {
        "OpenGL only (non-Vulkan)"
      },
    "Vulkan" to vulkanStr,
    "GPU Renderer" to (Build.HARDWARE.ifBlank { "Unknown" }),
    "Board" to Build.BOARD,
    "Kernel" to System.getProperty("os.version", "Unknown"),
  )
}

@Suppress("DEPRECATION")
@Serializable
object LibrariesScreen : Screen {
  @OptIn(ExperimentalMaterial3Api::class)
  @Composable
  override fun Content() {
    val context = LocalContext.current
    val backstack = LocalBackStack.current
    Scaffold(
      topBar = {
        TopAppBar(
          title = {
            Text(
              text = stringResource(id = R.string.pref_about_oss_libraries),
              style = MaterialTheme.typography.headlineSmall,
              fontWeight = FontWeight.ExtraBold,
              color = MaterialTheme.colorScheme.primary,
            )
          },
          navigationIcon = {
            IconButton(onClick = { backstack.popSafely() }) {
              Icon(
                imageVector = Icons.RoundedFilled.ArrowBack,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
              )
            }
          },
        )
      },
    ) { paddingValues ->
      Column(
        modifier =
          Modifier
            .fillMaxSize()
            .padding(paddingValues)
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        Text(
          text =
            androidx.compose.ui.res.stringResource(
              app.gyrolet.mpvrx.R.string.ui_core_open_source_dependencies_used_by_mpvrx,
            ),
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        OPEN_SOURCE_LIBRARIES.forEach { library ->
          Card(
            modifier =
              Modifier
                .fillMaxWidth()
                .clickable {
                  context.startActivity(
                    Intent(Intent.ACTION_VIEW, library.url.toUri()),
                  )
                },
            colors =
              CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
              ),
            shape = RoundedCornerShape(18.dp),
          ) {
            Column(
              modifier = Modifier.padding(16.dp),
              verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Text(
                  text = library.name,
                  style = MaterialTheme.typography.titleMedium,
                  fontWeight = FontWeight.Bold,
                  color = MaterialTheme.colorScheme.onSurface,
                  modifier = Modifier.weight(1f),
                )
                Text(
                  text = "v${library.version}",
                  style = MaterialTheme.typography.labelMedium,
                  fontWeight = FontWeight.SemiBold,
                  color = MaterialTheme.colorScheme.primary,
                )
              }
              Text(
                text = library.artifact,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.outline,
              )
              Text(
                text = stringResource(library.descriptionRes),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Text(
                  text = library.license,
                  style = MaterialTheme.typography.labelMedium,
                  color = MaterialTheme.colorScheme.secondary,
                )
                Text(
                  text = library.copyright,
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.outline,
                )
              }
            }
          }
        }
      }
    }
  }
}

private data class OpenSourceLibrary(
  val name: String,
  val artifact: String,
  @StringRes val descriptionRes: Int,
  val license: String,
  val url: String,
  val version: String,
  val copyright: String,
)

private val OPEN_SOURCE_LIBRARIES =
  listOf(
    OpenSourceLibrary(
      name = "Jetpack Compose",
      artifact = "androidx.compose",
      descriptionRes = R.string.oss_jetpack_compose_description,
      license = "Apache-2.0",
      url = "https://developer.android.com/jetpack/compose",
      version = "2026.05.00",
      copyright = "Copyright The Android Open Source Project",
    ),
    OpenSourceLibrary(
      name = "Material 3",
      artifact = "androidx.compose.material3:material3",
      descriptionRes = R.string.oss_material_3_description,
      license = "Apache-2.0",
      url = "https://developer.android.com/jetpack/androidx/releases/compose-material3",
      version = "1.5.0-alpha19",
      copyright = "Copyright The Android Open Source Project",
    ),
    OpenSourceLibrary(
      name = "Navigation 3",
      artifact = "androidx.navigation3:navigation3-runtime",
      descriptionRes = R.string.oss_navigation_3_description,
      license = "Apache-2.0",
      url = "https://developer.android.com/jetpack/androidx/releases/navigation3",
      version = "1.1.1",
      copyright = "Copyright The Android Open Source Project",
    ),
    OpenSourceLibrary(
      name = "Koin",
      artifact = "io.insert-koin",
      descriptionRes = R.string.oss_koin_description,
      license = "Apache-2.0",
      url = "https://insert-koin.io/",
      version = "4.2.1",
      copyright = "Copyright Arnaud Giuliani and Koin Contributors",
    ),
    OpenSourceLibrary(
      name = "Room",
      artifact = "androidx.room",
      descriptionRes = R.string.oss_room_description,
      license = "Apache-2.0",
      url = "https://developer.android.com/jetpack/androidx/releases/room",
      version = "2.8.4",
      copyright = "Copyright The Android Open Source Project",
    ),
    OpenSourceLibrary(
      name = "OkHttp",
      artifact = "com.squareup.okhttp3:okhttp",
      descriptionRes = R.string.oss_okhttp_description,
      license = "Apache-2.0",
      url = "https://square.github.io/okhttp/",
      version = "5.3.2",
      copyright = "Copyright 2019 Square, Inc.",
    ),
    OpenSourceLibrary(
      name = "kotlinx.serialization",
      artifact = "org.jetbrains.kotlinx:kotlinx-serialization-json",
      descriptionRes = R.string.oss_kotlinx_serialization_description,
      license = "Apache-2.0",
      url = "https://github.com/Kotlin/kotlinx.serialization",
      version = "1.11.0",
      copyright = "Copyright JetBrains s.r.o.",
    ),
    OpenSourceLibrary(
      name = "Accompanist Permissions",
      artifact = "com.google.accompanist:accompanist-permissions",
      descriptionRes = R.string.oss_accompanist_permissions_description,
      license = "Apache-2.0",
      url = "https://github.com/google/accompanist",
      version = "0.37.3",
      copyright = "Copyright Google LLC",
    ),
    OpenSourceLibrary(
      name = "MediaInfo Android",
      artifact = "com.github.marlboro-advance:mediainfoAndroid",
      descriptionRes = R.string.oss_mediainfo_android_description,
      license = "Open source",
      url = "https://github.com/marlboro-advance/mediainfoAndroid",
      version = "1.0.0-fix",
      copyright = "Copyright Marlboro Advance",
    ),
    OpenSourceLibrary(
      name = "SMBJ",
      artifact = "com.hierynomus:smbj",
      descriptionRes = R.string.oss_smbj_description,
      license = "Apache-2.0",
      url = "https://github.com/hierynomus/smbj",
      version = "0.14.0",
      copyright = "Copyright Jeroen van Erp",
    ),
    OpenSourceLibrary(
      name = "Commons Net",
      artifact = "commons-net:commons-net",
      descriptionRes = R.string.oss_commons_net_description,
      license = "Apache-2.0",
      url = "https://commons.apache.org/proper/commons-net/",
      version = "3.13.0",
      copyright = "Copyright The Apache Software Foundation",
    ),
    OpenSourceLibrary(
      name = "Sardine Android",
      artifact = "com.github.thegrizzlylabs:sardine-android",
      descriptionRes = R.string.oss_sardine_android_description,
      license = "Apache-2.0",
      url = "https://github.com/thegrizzlylabs/sardine-android",
      version = "0.9",
      copyright = "Copyright The Grizzly Labs",
    ),
    OpenSourceLibrary(
      name = "NanoHTTPD",
      artifact = "org.nanohttpd:nanohttpd",
      descriptionRes = R.string.oss_nanohttpd_description,
      license = "BSD-3-Clause",
      url = "https://github.com/NanoHttpd/nanohttpd",
      version = "2.3.1",
      copyright = "Copyright Paul S. Hawke, Jarno Elonen",
    ),
    OpenSourceLibrary(
      name = "FSAF",
      artifact = "com.github.K1rakishou:Fuck-Storage-Access-Framework",
      descriptionRes = R.string.oss_fsaf_description,
      license = "Apache-2.0",
      url = "https://github.com/K1rakishou/Fuck-Storage-Access-Framework",
      version = "1.1.3",
      copyright = "Copyright K1rakishou",
    ),
    OpenSourceLibrary(
      name = "TrueType Parser",
      artifact = "io.github.yubyf:truetypeparser-light",
      descriptionRes = R.string.oss_truetype_parser_description,
      license = "Apache-2.0",
      url = "https://github.com/yubyf/truetypeparser",
      version = "2.1.4",
      copyright = "Copyright yubyf",
    ),
    OpenSourceLibrary(
      name = "Compose Preference",
      artifact = "me.zhanghai.compose.preference:preference",
      descriptionRes = R.string.oss_compose_preference_description,
      license = "Apache-2.0",
      url = "https://github.com/zhanghai/ComposePreference",
      version = "2.2.0",
      copyright = "Copyright Zhang Hai",
    ),
    OpenSourceLibrary(
      name = "LazyColumnScrollbar",
      artifact = "com.github.nanihadesuka:LazyColumnScrollbar",
      descriptionRes = R.string.oss_lazycolumnscrollbar_description,
      license = "Apache-2.0",
      url = "https://github.com/Nanihadesuka/LazyColumnScrollbar",
      version = "2.2.0",
      copyright = "Copyright nanihadesuka",
    ),
    OpenSourceLibrary(
      name = "Reorderable",
      artifact = "sh.calvin.reorderable:reorderable",
      descriptionRes = R.string.oss_reorderable_description,
      license = "Apache-2.0",
      url = "https://github.com/Calvin-LL/Reorderable",
      version = "3.1.0",
      copyright = "Copyright Calvin Liang",
    ),
    OpenSourceLibrary(
      name = "Seeker",
      artifact = "com.github.abdallahmehiz:seeker",
      descriptionRes = R.string.oss_seeker_description,
      license = "Apache-2.0",
      url = "https://github.com/abdallahmehiz/seeker",
      version = "2.0.1",
      copyright = "Copyright Abdallah Mehiz",
    ),
    OpenSourceLibrary(
      name = "Sora Editor",
      artifact = "io.github.rosemoe:editor",
      descriptionRes = R.string.oss_sora_editor_description,
      license = "LGPL-2.1",
      url = "https://github.com/Rosemoe/sora-editor",
      version = "0.24.5",
      copyright = "Copyright Rosemoe",
    ),
    OpenSourceLibrary(
      name = "Media3",
      artifact = "androidx.media3",
      descriptionRes = R.string.oss_media3_description,
      license = "Apache-2.0",
      url = "https://developer.android.com/jetpack/androidx/releases/media3",
      version = "1.10.0",
      copyright = "Copyright The Android Open Source Project",
    ),
    OpenSourceLibrary(
      name = "Jsoup",
      artifact = "org.jsoup:jsoup",
      descriptionRes = R.string.oss_jsoup_description,
      license = "MIT",
      url = "https://jsoup.org/",
      version = "1.22.2",
      copyright = "Copyright Jonathan Hedley",
    ),
    OpenSourceLibrary(
      name = "AndroidX Core KTX",
      artifact = "androidx.core:core-ktx",
      descriptionRes = R.string.oss_androidx_core_ktx_description,
      license = "Apache-2.0",
      url = "https://developer.android.com/jetpack/androidx/releases/core",
      version = "1.18.0",
      copyright = "Copyright The Android Open Source Project",
    ),
    OpenSourceLibrary(
      name = "AndroidX Appcompat",
      artifact = "androidx.appcompat:appcompat",
      descriptionRes = R.string.oss_androidx_appcompat_description,
      license = "Apache-2.0",
      url = "https://developer.android.com/jetpack/androidx/releases/appcompat",
      version = "1.7.1",
      copyright = "Copyright The Android Open Source Project",
    ),
    OpenSourceLibrary(
      name = "AndroidX ConstraintLayout",
      artifact = "androidx.constraintlayout:constraintlayout",
      descriptionRes = R.string.oss_androidx_constraintlayout_description,
      license = "Apache-2.0",
      url = "https://developer.android.com/jetpack/androidx/releases/constraintlayout",
      version = "2.2.1",
      copyright = "Copyright The Android Open Source Project",
    ),
    OpenSourceLibrary(
      name = "AndroidX DocumentFile",
      artifact = "androidx.documentfile:documentfile",
      descriptionRes = R.string.oss_androidx_documentfile_description,
      license = "Apache-2.0",
      url = "https://developer.android.com/jetpack/androidx/releases/documentfile",
      version = "1.1.0",
      copyright = "Copyright The Android Open Source Project",
    ),
    OpenSourceLibrary(
      name = "AndroidX Media",
      artifact = "androidx.media:media",
      descriptionRes = R.string.oss_androidx_media_description,
      license = "Apache-2.0",
      url = "https://developer.android.com/jetpack/androidx/releases/media",
      version = "1.8.0",
      copyright = "Copyright The Android Open Source Project",
    ),
    OpenSourceLibrary(
      name = "AndroidX Palette",
      artifact = "androidx.palette:palette-ktx",
      descriptionRes = R.string.oss_androidx_palette_description,
      license = "Apache-2.0",
      url = "https://developer.android.com/jetpack/androidx/releases/palette",
      version = "1.0.0",
      copyright = "Copyright The Android Open Source Project",
    ),
    OpenSourceLibrary(
      name = "AndroidX Preference",
      artifact = "androidx.preference:preference-ktx",
      descriptionRes = R.string.oss_androidx_preference_description,
      license = "Apache-2.0",
      url = "https://developer.android.com/jetpack/androidx/releases/preference",
      version = "1.2.1",
      copyright = "Copyright The Android Open Source Project",
    ),
    OpenSourceLibrary(
      name = "AndroidX Profile Installer",
      artifact = "androidx.profileinstaller:profileinstaller",
      descriptionRes = R.string.oss_androidx_profile_installer_description,
      license = "Apache-2.0",
      url = "https://developer.android.com/jetpack/androidx/releases/profileinstaller",
      version = "1.4.1",
      copyright = "Copyright The Android Open Source Project",
    ),
    OpenSourceLibrary(
      name = "Google Material",
      artifact = "com.google.android.material:material",
      descriptionRes = R.string.oss_google_material_description,
      license = "Apache-2.0",
      url = "https://material.io/develop/android",
      version = "1.13.0",
      copyright = "Copyright Google LLC",
    ),
    OpenSourceLibrary(
      name = "Google Cast",
      artifact = "com.google.android.gms:play-services-cast-framework",
      descriptionRes = R.string.oss_google_cast_description,
      license = "Apache-2.0",
      url = "https://developers.google.com/cast",
      version = "21.4.0",
      copyright = "Copyright Google LLC",
    ),
    OpenSourceLibrary(
      name = "Material Symbols",
      artifact = "com.composables:icons-material-symbols",
      descriptionRes = R.string.oss_material_symbols_description,
      license = "Apache-2.0",
      url = "https://github.com/compose-icons/compose-icons",
      version = "2.2.1",
      copyright = "Copyright Google LLC / Composables",
    ),
    OpenSourceLibrary(
      name = "Kotlinx Immutable Collections",
      artifact = "org.jetbrains.kotlinx:kotlinx-collections-immutable",
      descriptionRes = R.string.oss_kotlinx_immutable_collections_description,
      license = "Apache-2.0",
      url = "https://github.com/Kotlin/kotlinx.collections.immutable",
      version = "0.4.0",
      copyright = "Copyright JetBrains s.r.o.",
    ),
    OpenSourceLibrary(
      name = "Curl Android",
      artifact = "io.github.vvb2060.ndk:curl",
      descriptionRes = R.string.oss_curl_android_description,
      license = "curl",
      url = "https://github.com/vvb2060/curl-android",
      version = "8.18.0",
      copyright = "Copyright Daniel Stenberg",
    ),
    OpenSourceLibrary(
      name = "Desugar JDK Libs",
      artifact = "com.android.tools:desugar_jdk_libs",
      descriptionRes = R.string.oss_desugar_jdk_libs_description,
      license = "Apache-2.0",
      url = "https://github.com/google/desugar_jdk_libs",
      version = "2.1.5",
      copyright = "Copyright Google LLC",
    ),
    OpenSourceLibrary(
      name = "AndroidX Biometric",
      artifact = "androidx.biometric:biometric",
      descriptionRes = R.string.oss_androidx_biometric_description,
      license = "Apache-2.0",
      url = "https://developer.android.com/jetpack/androidx/releases/biometric",
      version = "1.2.0-alpha05",
      copyright = "Copyright The Android Open Source Project",
    ),
    OpenSourceLibrary(
      name = "LeakCanary",
      artifact = "com.squareup.leakcanary:leakcanary-android",
      descriptionRes = R.string.oss_leakcanary_description,
      license = "Apache-2.0",
      url = "https://square.github.io/leakcanary/",
      version = "2.14",
      copyright = "Copyright 2015 Square, Inc.",
    ),
    OpenSourceLibrary(
      name = "libtorrent4j",
      artifact = "org.libtorrent4j:libtorrent4j",
      descriptionRes = R.string.oss_libtorrent4j_description,
      license = "MIT",
      url = "https://github.com/aldenml/libtorrent4j",
      version = "2.1.0-38",
      copyright = "Copyright Alden Torres",
    ),
    OpenSourceLibrary(
      name = "Inter Typeface",
      artifact = "rsms/inter",
      descriptionRes = R.string.oss_fonts_description,
      license = "OFL-1.1",
      url = "https://github.com/rsms/inter",
      version = "4.1",
      copyright = "Copyright (c) 2016-2024 Rasmus Andersson",
    ),
    OpenSourceLibrary(
      name = "Poppins Typeface",
      artifact = "itfoundry/poppins",
      descriptionRes = R.string.oss_fonts_description,
      license = "OFL-1.1",
      url = "https://github.com/itfoundry/Poppins",
      version = "4.003",
      copyright = "Copyright (c) 2014-2015 Indian Type Foundry",
    ),
    OpenSourceLibrary(
      name = "Roboto Flex Typeface",
      artifact = "googlefonts/roboto-flex",
      descriptionRes = R.string.oss_fonts_description,
      license = "OFL-1.1",
      url = "https://github.com/googlefonts/roboto-flex",
      version = "3.200",
      copyright = "Copyright 2022 The Roboto Flex Project Authors",
    ),
    OpenSourceLibrary(
      name = "Nunito Sans Typeface",
      artifact = "googlefonts/nunito",
      descriptionRes = R.string.oss_fonts_description,
      license = "OFL-1.1",
      url = "https://github.com/googlefonts/nunito",
      version = "3.601",
      copyright = "Copyright 2016 The Nunito Sans Project Authors",
    ),
    OpenSourceLibrary(
      name = "Plus Jakarta Sans Typeface",
      artifact = "tokotype/plus-jakarta-sans",
      descriptionRes = R.string.oss_fonts_description,
      license = "OFL-1.1",
      url = "https://github.com/tokotype/plus-jakarta-sans",
      version = "2.8",
      copyright = "Copyright (c) 2020 Tokotype, Gumpita Rahayu",
    ),
  )
