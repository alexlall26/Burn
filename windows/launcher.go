package main

import (
	"archive/zip"
	"bytes"
	"crypto/sha256"

	"fmt"
	"io"
	"os"
	"os/exec"
	"path/filepath"
	"syscall"
	"unsafe"
)

const version = "5dd3d47d2ff613c0b454381ce5c52ab8afadf84576142efec4259c9da65aadbc"

func install(root string) (string, error) {
	dst := filepath.Join(root, version)
	app := filepath.Join(dst, "Burn", "Burn.exe")
	if _, err := os.Stat(app); err == nil {
		return app, nil
	}
	if err := os.MkdirAll(root, 0700); err != nil {
		return "", err
	}
	stage, err := os.MkdirTemp(root, "unpack-")
	if err != nil {
		return "", err
	}
	defer os.RemoveAll(stage)
	exe, err := os.Executable()
	if err != nil {
		return "", err
	}
	parts, err := filepath.Glob(filepath.Join(filepath.Dir(exe), "windows", "pkg-*"))
	if err != nil {
		return "", err
	}
	var payload bytes.Buffer
	for _, part := range parts {
		f, err := os.Open(part)
		if err != nil {
			return "", err
		}
		_, err = io.Copy(&payload, f)
		f.Close()
		if err != nil {
			return "", err
		}
	}
	if fmt.Sprintf("%x", sha256.Sum256(payload.Bytes())) != version {
		return "", fmt.Errorf("extract the entire GitHub ZIP, including the windows folder, and try again")
	}
	archive, err := zip.NewReader(bytes.NewReader(payload.Bytes()), int64(payload.Len()))
	if err != nil {
		return "", err
	}
	for _, f := range archive.File {
		name := filepath.FromSlash(f.Name)
		if !filepath.IsLocal(name) {
			return "", fmt.Errorf("invalid package entry")
		}
		target := filepath.Join(stage, name)
		if f.FileInfo().IsDir() {
			if err = os.MkdirAll(target, 0700); err != nil {
				return "", err
			}
			continue
		}
		if err = os.MkdirAll(filepath.Dir(target), 0700); err != nil {
			return "", err
		}
		in, err := f.Open()
		if err != nil {
			return "", err
		}
		out, err := os.Create(target)
		if err != nil {
			in.Close()
			return "", err
		}
		_, writeErr := io.Copy(out, in)
		closeErr := out.Close()
		in.Close()
		if writeErr != nil {
			return "", writeErr
		}
		if closeErr != nil {
			return "", closeErr
		}
	}
	if err = os.Rename(stage, dst); err != nil {
		if _, check := os.Stat(app); check != nil {
			return "", err
		}
	}
	return app, nil
}

func run() error {
	cache, err := os.UserCacheDir()
	if err != nil {
		return err
	}
	app, err := install(filepath.Join(cache, "Burn", "packages"))
	if err != nil {
		return err
	}
	cmd := exec.Command(app)
	cmd.Dir = filepath.Dir(app)
	return cmd.Run()
}

func main() {
	if err := run(); err != nil {
		msg, _ := syscall.UTF16PtrFromString("Burn could not open.\n\n" + err.Error())
		title, _ := syscall.UTF16PtrFromString("Burn")
		syscall.NewLazyDLL("user32.dll").NewProc("MessageBoxW").Call(0, uintptr(unsafe.Pointer(msg)), uintptr(unsafe.Pointer(title)), 0x10)
		os.Exit(1)
	}
}
