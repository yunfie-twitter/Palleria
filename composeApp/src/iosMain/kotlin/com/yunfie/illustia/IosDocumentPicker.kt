package com.yunfie.illustia

import com.yunfie.illustia.platform.DocumentIo
import com.yunfie.illustia.settings.AppSettings
import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSDocumentDirectory
import platform.Foundation.NSSearchPathForDirectoriesInDomains
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSURL
import platform.Foundation.NSUUID
import platform.Foundation.NSUserDomainMask
import platform.UIKit.UIActivityViewController
import platform.UIKit.UIApplication
import platform.UIKit.UIDocumentPickerDelegateProtocol
import platform.UIKit.UIDocumentPickerViewController
import platform.UIKit.UIViewController
import platform.UIKit.UIWindowScene
import platform.UniformTypeIdentifiers.UTTypeJSON
import platform.darwin.NSObject

/**
 * iOS 版のバックアップ入出力。
 *
 * Android の SAF（`CreateDocument` / `OpenDocument`）に相当する操作を、
 * エクスポートは `UIActivityViewController`（共有シート）、インポートは
 * `UIDocumentPickerViewController` で行う。実際の書き込み・読み込みは
 * [IosDocumentIo] が `file://` URI で担う。
 *
 * エクスポートは「一時ファイルへ書き出してから共有シートで保存先を選ぶ」方式にする。
 * 共有シートならユーザーがファイル App や他アプリを選べるため。
 */
@OptIn(ExperimentalForeignApi::class)
class IosBackupHost(
    private val documentIo: DocumentIo,
) {
    private var importDelegate: IosImportDelegate? = null

    /** バックアップを一時ファイルへ書き出して共有シートを開く。 */
    fun export(settings: AppSettings) {
        val path = newStagingPath()
        documentIo.export(NSURL.fileURLWithPath(path).absoluteString ?: return, settings)
        present(
            UIActivityViewController(
                activityItems = listOf(NSURL.fileURLWithPath(path)),
                applicationActivities = null,
            ),
        )
    }

    /** ファイル選択を開き、選ばれた JSON を [onPicked] へ `file://` URI で渡す。 */
    fun import(onPicked: (String) -> Unit) {
        val delegate =
            IosImportDelegate { uri ->
                importDelegate = null
                onPicked(uri)
            }
        importDelegate = delegate
        val picker = UIDocumentPickerViewController(forOpeningContentTypes = listOf(UTTypeJSON), asCopy = true)
        picker.delegate = delegate
        present(picker)
    }

    private fun newStagingPath(): String {
        val documents =
            NSSearchPathForDirectoriesInDomains(NSDocumentDirectory, NSUserDomainMask, true)
                .firstOrNull() as? String
                ?: NSTemporaryDirectory()
        return "$documents/illustia-data-${NSUUID().UUIDString}.json"
    }

    private fun present(controller: UIViewController) {
        val root =
            UIApplication.sharedApplication.connectedScenes
                .mapNotNull { (it as? UIWindowScene)?.keyWindow?.rootViewController }
                .firstOrNull() ?: return
        root.presentViewController(controller, animated = true, completion = null)
    }
}

@OptIn(ExperimentalForeignApi::class)
private class IosImportDelegate(
    private val onPicked: (String) -> Unit,
) : NSObject(),
    UIDocumentPickerDelegateProtocol {
    override fun documentPicker(
        controller: UIDocumentPickerViewController,
        didPickDocumentsAtURLs: List<*>,
    ) {
        val picked = didPickDocumentsAtURLs.firstOrNull() as? NSURL ?: return
        onPicked(picked.absoluteString ?: return)
    }

    override fun documentPickerWasCancelled(controller: UIDocumentPickerViewController) = Unit
}
