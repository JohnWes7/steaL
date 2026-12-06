"""打包 refresh Lambda：按 uv.lock 装 Linux arm64 依赖 + sale_events 包 + 入口文件，输出到 build/refresh/。
Builds the refresh Lambda: Linux arm64 dependencies pinned by uv.lock, the sale_events package and the entry
files, all into build/refresh/.

用法 / Usage（在任意位置 / from anywhere）: uv run python scripts/build_refresh_lambda.py
Terraform 用 terraform_data + local-exec 调它（源码变了才重跑，见 infra/lambda_sale_events_refresh.tf）；zip 由 Terraform 的 archive_file 打。
Terraform calls it through terraform_data + local-exec (only when the source changed, see infra/lambda_sale_events_refresh.tf);
Terraform's archive_file makes the zip.

用 Python 而不是 shell 脚本：Windows 上 local-exec 默认用 cmd 执行，跑不了 .sh；两台开发机共用这一份。
Python rather than a shell script: local-exec runs through cmd on Windows, which cannot run .sh; both dev machines
share this one script.
"""

import shutil
import subprocess
from pathlib import Path

BACKEND_ROOT = Path(__file__).resolve().parent.parent
BUILD_ROOT = BACKEND_ROOT / "build"
PACKAGE_DIR = BUILD_ROOT / "refresh"
REQUIREMENTS = BUILD_ROOT / "refresh-requirements.txt"

# Lambda 运行时：python3.12、arm64（Graviton）。
# Lambda runtime: python3.12 on arm64 (Graviton).
PYTHON_VERSION = "3.12"
PYTHON_PLATFORM = "aarch64-manylinux2014"

ENTRY_FILES = [
    BACKEND_ROOT / "functions" / "sale_events_refresh" / "refresh_handler.py",
    BACKEND_ROOT / "functions" / "sale_events_refresh" / "s3_store.py",
]


def run(arguments: list[str]) -> None:
    """在 backend/ 下跑一条命令，失败就抛异常（让 terraform apply 停下）。
    Runs one command in backend/ and raises on failure (which stops terraform apply).
    """
    subprocess.run(arguments, cwd=BACKEND_ROOT, check=True)


def folder_size_mb(folder: Path) -> float:
    files = [path for path in folder.rglob("*") if path.is_file()]
    sizes = [path.stat().st_size for path in files]
    return sum(sizes) / 1024 / 1024


def main() -> None:
    shutil.rmtree(PACKAGE_DIR, ignore_errors=True)
    PACKAGE_DIR.mkdir(parents=True)

    # 1. 从 uv.lock 导出精确版本（不装「最新」：云上版本要和本地测试一致）。
    # 1. Export exact versions from uv.lock (never "latest": the cloud must match what was tested locally).
    run([
        "uv", "export", "--frozen", "--no-dev", "--no-emit-project",
        "--format", "requirements-txt",
        "--output-file", str(REQUIREMENTS),
        "--quiet",
    ])

    # 2. 按 Lambda 的平台装依赖，只要预编译的 wheel（开发机是 macOS / Windows，不能编译 Linux 版）。
    # 2. Install dependencies for the Lambda platform, wheels only (dev machines are macOS / Windows and cannot
    #    build Linux ones).
    run([
        "uv", "pip", "install",
        "--requirements", str(REQUIREMENTS),
        "--target", str(PACKAGE_DIR),
        "--python-version", PYTHON_VERSION,
        "--python-platform", PYTHON_PLATFORM,
        "--only-binary", ":all:",
        "--quiet",
    ])

    # 3. 装 sale_events 包本身（纯 Python，不带依赖）。
    # 3. Install the sale_events package itself (pure Python, without dependencies).
    run([
        "uv", "pip", "install", ".",
        "--no-deps",
        "--target", str(PACKAGE_DIR),
        "--python-version", PYTHON_VERSION,
        "--python-platform", PYTHON_PLATFORM,
        "--quiet",
    ])

    # 4. 入口文件放在 zip 根目录，handler 写 refresh_handler.handler。
    # 4. Entry files go at the zip root; the handler is refresh_handler.handler.
    for entry_file in ENTRY_FILES:
        shutil.copy(entry_file, PACKAGE_DIR / entry_file.name)

    # 去掉运行时用不到的东西。bin/ 里是依赖的命令行脚本，第一行写着本机 Python 的绝对路径，
    # 留着会让两台机器打出来的 zip 不一样、每次换机器 apply 都重新上传。
    # Drop what the runtime does not need. bin/ holds the dependencies' command-line scripts, whose first line is
    # this machine's Python path; keeping it makes each machine's zip differ and re-uploads on every switch.
    shutil.rmtree(PACKAGE_DIR / "bin", ignore_errors=True)
    cache_folders = list(PACKAGE_DIR.rglob("__pycache__"))
    for cache_folder in cache_folders:
        shutil.rmtree(cache_folder, ignore_errors=True)

    print(f"{PACKAGE_DIR}: {folder_size_mb(PACKAGE_DIR):.1f} MB")


if __name__ == "__main__":
    main()
