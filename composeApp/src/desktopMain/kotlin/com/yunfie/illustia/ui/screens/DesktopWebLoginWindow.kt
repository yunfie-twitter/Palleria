package com.yunfie.illustia.ui.screens

import com.yunfie.illustia.data.pixivLoginCodeOrNull
import javafx.application.Platform
import javafx.embed.swing.JFXPanel
import javafx.scene.Scene
import javafx.scene.web.WebView
import java.awt.BorderLayout
import java.awt.Dimension
import java.awt.FlowLayout
import java.awt.event.WindowAdapter
import java.awt.event.WindowEvent
import javax.swing.BorderFactory
import javax.swing.BoxLayout
import javax.swing.JButton
import javax.swing.JFrame
import javax.swing.JLabel
import javax.swing.JPanel
import javax.swing.JTextField
import javax.swing.SwingUtilities

/**
 * デスクトップの Pixiv ログインを、JavaFX WebView を載せた独立ウィンドウで開く。
 *
 * Compose のダイアログの中に SwingPanel を埋め込むと、miuix の OverlayDialog が使う
 * コンポーズ用ポップアップ層とヘビーウェイト Swing コンポーネントが噛み合わず、
 * 中身が描画されない。そこで OS の実ウィンドウ（JFrame）に JavaFX WebView をそのまま
 * 載せ、Pixiv のログインページを表示する。
 *
 * `pixiv://account/login?code=...` へ遷移した時点で [pixivLoginCodeOrNull] がコードを
 * 取り出し、[onComplete] に渡す。WebView が使えない環境向けに、下部にコールバック URL を
 * 貼り付ける入力欄も置く。
 */
fun showDesktopWebLoginWindow(
    authorizationUrl: String,
    onDismiss: () -> Unit,
    onComplete: (String) -> Unit,
) {
    val frame = JFrame("Pixiv ログイン")
    frame.defaultCloseOperation = JFrame.DISPOSE_ON_CLOSE
    frame.layout = BorderLayout()
    frame.minimumSize = Dimension(900, 640)

    val fxPanel = JFXPanel()
    frame.add(fxPanel, BorderLayout.CENTER)

    var completed = false

    fun finish(code: String?) {
        if (completed || code.isNullOrBlank()) return
        completed = true
        SwingUtilities.invokeLater {
            frame.isVisible = false
            frame.dispose()
        }
        onComplete(code)
    }

    Platform.runLater {
        val webView = WebView()
        webView.engine.locationProperty().addListener { _, _, location ->
            if (location != null) pixivLoginCodeOrNull(location)?.let(::finish)
        }
        webView.engine.load(authorizationUrl)
        fxPanel.scene = Scene(webView)
    }

    val bottom = JPanel()
    bottom.layout = BoxLayout(bottom, BoxLayout.Y_AXIS)
    bottom.border = BorderFactory.createEmptyBorder(8, 12, 12, 12)

    val input = JTextField()
    val submit = JButton("ログイン")
    submit.addActionListener {
        val raw = input.text.trim()
        finish(pixivLoginCodeOrNull(raw) ?: raw.ifBlank { null })
    }
    val pasteRow = JPanel(FlowLayout(FlowLayout.LEFT, 8, 4))
    pasteRow.add(JLabel("コールバック URL / code:"))
    input.columns = 40
    pasteRow.add(input)
    pasteRow.add(submit)
    bottom.add(pasteRow)
    bottom.add(
        JLabel("画面が真っ白なときは、ブラウザでログインしてコールバック URL を貼り付けてください。"),
    )
    frame.add(bottom, BorderLayout.SOUTH)

    frame.setSize(1000, 760)
    frame.setLocationRelativeTo(null)
    frame.isVisible = true

    frame.addWindowListener(
        object : WindowAdapter() {
            override fun windowClosed(e: WindowEvent?) {
                if (!completed) onDismiss()
            }
        },
    )
}
